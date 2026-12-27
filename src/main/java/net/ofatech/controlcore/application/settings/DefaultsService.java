package net.ofatech.controlcore.application.settings;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import net.ofatech.controlcore.application.keymaps.KeymapsEditor;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.snapshot.SnapshotService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.settings.DefaultsView;
import net.ofatech.controlcore.domain.model.settings.DefaultsView.Section;
import net.ofatech.controlcore.domain.model.settings.PermissionsView;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSearch;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot.Part;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class DefaultsService {

    private record Target(SettingsEditor editor, SettingScope scope, Optional<PlayerId> player) {}

    private final SettingsRegistry settings;
    private final ServerConfigEditor serverConfig;
    private final KeymapsEditor keymaps;
    private final SettingPermissionPolicy policy;
    private final PermissionsEditor permissions;
    private final SnapshotService snapshots;
    private final Texts texts;

    public DefaultsService(
            SettingsRegistry settings,
            ServerConfigEditor serverConfig,
            KeymapsEditor keymaps,
            SettingPermissionPolicy policy,
            PermissionsEditor permissions,
            SnapshotService snapshots,
            Texts texts) {
        this.settings = settings;
        this.serverConfig = serverConfig;
        this.keymaps = keymaps;
        this.policy = policy;
        this.permissions = permissions;
        this.snapshots = snapshots;
        this.texts = texts;
    }

    public DefaultsView viewedBy(PlayerId viewer, String name) {
        Optional<PlayerId> who = Optional.of(viewer);
        Actor actor = Actor.player(viewer, name);
        Translator tr = texts.forPlayer(who);
        return new DefaultsView() {
            @Override
            public int count(Section section, Predicate<String> shown) {
                return DefaultsService.this.count(section, shown, who);
            }

            @Override
            public boolean savesFirst(Section section) {
                return DefaultsService.this.savesFirst(section, who);
            }

            @Override
            public Result<String> restore(Section section, Predicate<String> shown) {
                return DefaultsService.this.restore(section, shown, who, actor, tr);
            }
        };
    }

    public int count(Section section, Predicate<String> shown, Optional<PlayerId> who) {
        Result<Integer> counted = check(section, shown, who);
        return counted.isSuccess() ? counted.value() : 0;
    }

    public Result<Integer> check(Section section, Predicate<String> shown, Optional<PlayerId> who) {
        if (section == Section.PERMISSIONS) {
            return admin(who)
                    ? Result.success(ruled(shown, texts.forPlayer(who)).size())
                    : forbidden();
        }
        return target(section, who)
                .map(target -> resettable(target, shown).size()
                        + resettableLayers(section, shown, who).values().stream()
                                .mapToInt(values ->
                                        values.world().size() + (values.server().isPresent() ? 1 : 0))
                                .sum());
    }

    public boolean savesFirst(Section section, Optional<PlayerId> who) {
        return section.serverWide() && snapshots.mayUse(who);
    }

    public Result<String> restore(
            Section section, Predicate<String> shown, Optional<PlayerId> who, Actor actor, Translator tr) {
        List<String> rows = new ArrayList<>();
        Map<SettingId, LayerValues> layers = resettableLayers(section, shown, who);
        Optional<Target> target = Optional.empty();
        if (section == Section.PERMISSIONS) {
            if (!admin(who)) {
                return forbidden();
            }
            ruled(shown, tr).forEach(entry -> rows.add(entry.target()));
        } else {
            Result<Target> found = target(section, who);
            if (found.isFailure()) {
                return Result.failure(found.error());
            }
            target = Optional.of(found.value());
            resettable(found.value(), shown)
                    .forEach(snapshot -> rows.add(snapshot.id().toString()));
        }
        if (rows.isEmpty() && layers.isEmpty()) {
            return Result.success(tr.t("controlcore.panel.defaults.nothing"));
        }
        String safety = "";
        if (savesFirst(section, who)) {
            Result<Snapshot> saved = snapshots.saveBefore("defaults", parts(section), Set.of(), who, actor);
            if (saved.isFailure()) {
                return Result.failure(saved.error());
            }
            safety = " "
                    + tr.t(
                            "controlcore.snapshots.safety_saved",
                            "name",
                            saved.value().name());
        }
        int[] done = {0};
        List<String> notReset = new ArrayList<>();
        if (target.isEmpty()) {
            PermissionsView view = permissions.viewedBy(tr);
            for (String row : rows) {
                done[0] += view.reset(row).isSuccess() ? 1 : 0;
            }
        } else {
            Target chosen = target.get();
            // Any order ends on the defaults: a switch that is off does not hold back the setting that needs it.
            List<SettingsRegistry.Refusal> refused = settings.restoring(() -> {
                for (SettingSnapshot snapshot : resettable(chosen, rows::contains)) {
                    if (chosen.editor().reset(snapshot.id(), chosen.player()).isSuccess()) {
                        done[0]++;
                    } else {
                        notReset.add(snapshot.id().toString());
                    }
                }
                layers.forEach((id, values) -> {
                    if (values.server().isPresent()) {
                        if (settings.resetServerDefault(id).isSuccess()) {
                            done[0]++;
                        } else {
                            notReset.add(id.toString());
                        }
                    }
                    for (String world : values.world().keySet()) {
                        if (settings.resetWorld(id, world).isSuccess()) {
                            done[0]++;
                        } else {
                            notReset.add(id.toString());
                        }
                    }
                });
            });
            for (SettingsRegistry.Refusal refusal : refused) {
                done[0]--;
                notReset.add(refusal.id().toString());
            }
        }
        String text = tr.t("controlcore.panel.defaults.done", "count", done[0]);
        if (!notReset.isEmpty()) {
            text += " " + tr.t("controlcore.panel.defaults.not_reset", "names", String.join(", ", notReset));
        }
        return Result.success(text + safety);
    }

    public Predicate<String> matching(
            Section section, Optional<String> world, String search, Optional<PlayerId> who, Translator tr) {
        SettingSearch wanted = SettingSearch.parse(search);
        Set<String> ids = new HashSet<>();
        if (section == Section.PERMISSIONS) {
            if (admin(who)) {
                permissions.viewedBy(tr).list().stream()
                        .filter(entry -> entry.matches(wanted))
                        .forEach(entry -> ids.add(entry.target()));
            }
            return ids::contains;
        }
        target(section, who)
                .onSuccess(target -> target.editor().snapshot(target.scope(), target.player()).stream()
                        .filter(snapshot ->
                                section != Section.SERVER_CONFIGS || ServerConfigEditor.inWorld(snapshot.id(), world))
                        .filter(snapshot -> wanted.matches(
                                snapshot, tr, section == Section.KEYMAPS_SERVER || section == Section.KEYMAPS_MINE))
                        .forEach(snapshot -> ids.add(snapshot.id().toString())));
        if (section == Section.MOD_SETTINGS && policy.mayChangeLayer(who).isSuccess()) {
            for (SettingDefinition<?> definition : settings.definitions()) {
                if (definition.isLayered()) {
                    settings.read(definition.id(), Optional.empty()).onSuccess(snapshot -> {
                        if (wanted.matches(snapshot, tr, false)) {
                            ids.add(snapshot.id().toString());
                        }
                    });
                }
            }
        }
        return ids::contains;
    }

    private Map<SettingId, LayerValues> resettableLayers(
            Section section, Predicate<String> shown, Optional<PlayerId> who) {
        if (section != Section.MOD_SETTINGS || policy.mayChangeLayer(who).isFailure()) {
            return Map.of();
        }
        Map<SettingId, LayerValues> result = new java.util.TreeMap<>();
        settings.storedLayers().forEach((id, values) -> {
            if (shown.test(id.toString())
                    && settings.definition(id)
                            .filter(SettingDefinition::isLayered)
                            .isPresent()) {
                result.put(id, values);
            }
        });
        return result;
    }

    private static List<SettingSnapshot> resettable(Target target, Predicate<String> shown) {
        return target.editor().snapshot(target.scope(), target.player()).stream()
                .filter(snapshot -> snapshot.overridden()
                        && snapshot.access() != SettingAccess.READ_ONLY
                        && shown.test(snapshot.id().toString()))
                .toList();
    }

    private List<PermissionsView.Entry> ruled(Predicate<String> shown, Translator tr) {
        return permissions.viewedBy(tr).list().stream()
                .filter(entry -> (!entry.view().isBlank() || !entry.edit().isBlank()) && shown.test(entry.target()))
                .toList();
    }

    private Result<Target> target(Section section, Optional<PlayerId> who) {
        return switch (section) {
            case MOD_SETTINGS ->
                Result.success(new Target(policy.editor(settings, who), SettingScope.SERVER, Optional.empty()));
            case SERVER_CONFIGS ->
                Result.success(new Target(policy.editor(serverConfig, who), SettingScope.SERVER, Optional.empty()));
            case PREFS ->
                who.isEmpty()
                        ? playersOnly()
                        : Result.success(new Target(policy.editor(settings, who), SettingScope.PLAYER, who));
            case KEYMAPS_MINE ->
                who.isEmpty() ? playersOnly() : Result.success(new Target(keys(who.get()), SettingScope.PLAYER, who));
            case KEYMAPS_SERVER ->
                !admin(who)
                        ? forbidden()
                        : Result.success(new Target(
                                who.<SettingsEditor>map(this::keys).orElse(keymaps),
                                SettingScope.SERVER,
                                Optional.empty()));
            case PERMISSIONS -> forbidden();
        };
    }

    private KeymapsEditor keys(PlayerId player) {
        return keymaps.viewedBy(player, policy);
    }

    private boolean admin(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    static Set<Part> parts(Section section) {
        return switch (section) {
            case SERVER_CONFIGS -> EnumSet.of(Part.CONFIG, Part.WORLDS);
            case KEYMAPS_SERVER -> EnumSet.of(Part.KEYS);
            case PERMISSIONS -> EnumSet.of(Part.PERMISSIONS);
            default -> EnumSet.of(Part.SETTINGS);
        };
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Defaults.Forbidden",
                Text.key("controlcore.errors.defaults.forbidden", "Only admins can restore that section.")));
    }

    private static <T> Result<T> playersOnly() {
        return Result.failure(Error.validation(
                "Commands.PlayersOnly",
                Text.key("controlcore.commands.players_only", "Only players can use this command.")));
    }
}
