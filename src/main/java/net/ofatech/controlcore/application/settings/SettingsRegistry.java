package net.ofatech.controlcore.application.settings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingRule;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class SettingsRegistry implements SettingsEditor {

    public static final String PLAYER_KEY_PREFIX = "setting:";

    private static final Comparator<SettingSnapshot> DISPLAY_ORDER = Comparator.comparing(
                    (SettingSnapshot snapshot) -> snapshot.definition().heading())
            .thenComparing(SettingSnapshot::id);

    private final Map<SettingId, Function<String, Result<Void>>> rules = new ConcurrentHashMap<>();
    private final Map<SettingId, Function<String, Result<Void>>> modRules = new ConcurrentHashMap<>();
    private final ThreadLocal<Restore> restore = new ThreadLocal<>();
    private final SettingStore store;
    private final PlayerData playerData;
    private final EventPublisher publisher;
    private final ControlCoreEvents events;
    private final Log log;
    private final ModNames modNames;
    private final Map<SettingId, SettingDefinition<?>> definitions = new ConcurrentHashMap<>();
    private final Map<SettingId, Text> listedUnder = new ConcurrentHashMap<>();
    private final Set<String> reportedInvalid = ConcurrentHashMap.newKeySet();
    private final Set<String> reportedDependency = ConcurrentHashMap.newKeySet();
    private final Map<String, SettingPermission> categoryPermissions = new ConcurrentHashMap<>();
    private final Set<SettingId> warnedReplaced = ConcurrentHashMap.newKeySet();

    public SettingsRegistry(
            SettingStore store,
            PlayerData playerData,
            EventPublisher publisher,
            ControlCoreEvents events,
            Log log,
            ModNames modNames) {
        this.store = store;
        this.playerData = playerData;
        this.publisher = publisher;
        this.events = events;
        this.log = log;
        this.modNames = modNames;
    }

    /** Registers a setting of this mod that is listed under another mod's name, the one that added what it is about. */
    public <T> Result<Setting<T>> register(SettingDefinition<T> definition, Text shownUnder) {
        listedUnder.put(definition.id(), shownUnder);
        return register(definition);
    }

    public <T> Result<Setting<T>> register(SettingDefinition<T> definition) {
        Objects.requireNonNull(definition, "definition");
        Text listed = listedUnder.get(definition.id());
        definition = definition.withModName(
                listed != null ? listed : modNames.of(definition.id().namespace()));
        SettingDefinition<?> existing = definitions.putIfAbsent(definition.id(), definition);
        if (existing != null) {
            if (existing.scope() != definition.scope()
                    || existing.type().valueType() != definition.type().valueType()) {
                return Result.failure(Error.conflict(
                        "Settings.Conflict",
                        Text.key("controlcore.errors.settings.conflict", "{id} is already registered as a {existing}.")
                                .with("id", definition.id(), "existing", describe(existing))));
            }
            definitions.put(definition.id(), definition);
            log.debug("Setting " + definition.id() + " re-registered");
            // A reload registers the same definition again; a different one is a second mod, or a changed jar.
            if (!existing.equals(definition) && warnedReplaced.add(definition.id())) {
                log.warn("Setting " + definition.id()
                        + " was registered again with a different definition and replaced the first. If two mods use"
                        + " this id, the one that registered last wins and the load order decides.");
            }
        } else {
            log.debug("Setting " + definition.id() + " registered");
        }
        return Result.success(new Handle<>(definition.id(), definition.type().valueType()));
    }

    public void setModName(String modId, Text name) {
        Objects.requireNonNull(modId, "modId");
        modNames.set(modId, name);
        Text shown = modNames.of(modId);
        definitions.replaceAll(
                (id, definition) -> id.namespace().equalsIgnoreCase(modId.strip()) && !listedUnder.containsKey(id)
                        ? definition.withModName(shown)
                        : definition);
    }

    public Text modName(String modId) {
        return modNames.of(modId);
    }

    public void setCategoryPermission(String category, SettingPermission rule) {
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(rule, "rule");
        String key = category.strip().toLowerCase(Locale.ROOT);
        if (rule.isInherit()) {
            categoryPermissions.remove(key);
        } else {
            categoryPermissions.put(key, rule);
        }
    }

    public SettingPermission categoryPermission(String category) {
        return category == null
                ? SettingPermission.INHERIT
                : categoryPermissions.getOrDefault(
                        category.strip().toLowerCase(Locale.ROOT), SettingPermission.INHERIT);
    }

    public Optional<SettingDefinition<?>> definition(SettingId id) {
        return Optional.ofNullable(definitions.get(id));
    }

    public List<SettingDefinition<?>> definitions() {
        return definitions.values().stream()
                .sorted(Comparator.comparing(SettingDefinition::id))
                .<SettingDefinition<?>>map(definition -> definition)
                .toList();
    }

    @Override
    public List<SettingSnapshot> snapshot(SettingScope scope, Optional<PlayerId> player) {
        return definitions.values().stream()
                .filter(definition -> definition.scope() == scope)
                .map(definition -> snapshotOf(definition, player))
                .sorted(DISPLAY_ORDER)
                .toList();
    }

    @Override
    public Result<SettingSnapshot> read(SettingId id, Optional<PlayerId> player) {
        return find(id).map(definition -> snapshotOf(definition, player));
    }

    @Override
    public Subscription onAnyChange(Consumer<? super SettingChanged> listener) {
        return events.subscribe(SettingChanged.class, listener);
    }

    @Override
    public Result<SettingSnapshot> write(SettingId id, Optional<PlayerId> player, String text) {
        return find(id).flatMap(definition -> writeText(definition, player, text));
    }

    @Override
    public Result<SettingSnapshot> reset(SettingId id, Optional<PlayerId> player) {
        return find(id).flatMap(definition -> checkScope(definition, player)
                .flatMap(ok -> enabled(definition, player))
                .flatMap(ok -> allowedDefault(definition))
                .map(ignored -> {
                    putRaw(definition, player, Optional.empty());
                    return snapshotOf(definition, player);
                }));
    }

    private Result<SettingDefinition<?>> find(SettingId id) {
        SettingDefinition<?> definition = definitions.get(id);
        return definition != null
                ? Result.success(definition)
                : Result.failure(Error.notFound(
                        "Settings.UnknownSetting",
                        Text.key("controlcore.errors.settings.unknown_setting", "There is no setting {id}.")
                                .with("id", id)));
    }

    /** A rule between settings, asked before a value is kept. */
    public void require(SettingId id, Function<String, Result<Void>> rule) {
        rules.put(id, rule);
    }

    /**
     * A rule a mod put on its setting through the API. A rule that throws is logged and lets the change through: a
     * broken rule never locks a setting.
     */
    public Result<Void> requireFromMod(SettingId id, SettingRule rule) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(rule, "rule");
        if (id.namespace().equalsIgnoreCase("controlcore")) {
            return Result.failure(Error.forbidden(
                    "Settings.OwnSetting",
                    Text.key(
                                    "controlcore.errors.settings.own_setting",
                                    "{id} is a ControlCore setting; a mod can only check its own.")
                            .with("id", id)));
        }
        return find(id).map(definition -> {
            modRules.put(id, value -> {
                try {
                    return rule.check(value);
                } catch (RuntimeException e) {
                    log.warn("The rule on setting " + id + " threw " + e + "; the change was let through");
                    return Result.success();
                }
            });
            return null;
        });
    }

    /** A change to a setting that depends on one that is off is refused, whoever asks and by whatever way. */
    private Result<Void> enabled(SettingDefinition<?> definition, Optional<PlayerId> player) {
        if (restore.get() != null) {
            return Result.success();
        }
        return disabledBy(definition, player)
                .<Result<Void>>map(off -> Result.failure(Error.conflict(
                        "Settings.Disabled",
                        Text.key(
                                        "controlcore.errors.settings.disabled",
                                        "{id} can be changed only while {other} is on.")
                                .with("id", definition.id(), "other", off.id()))))
                .orElseGet(Result::success);
    }

    /**
     * The nearest setting that is off in the chain this one depends on, or empty when it can be changed. A link that
     * cannot be followed (missing, not on/off, a player preference under a server setting, or a circle) is logged once
     * and counts as no dependency, so a wrong declaration never locks a setting.
     */
    private Optional<SettingDefinition<?>> disabledBy(SettingDefinition<?> definition, Optional<PlayerId> player) {
        Set<SettingId> seen = new HashSet<>();
        SettingDefinition<?> current = definition;
        while (seen.add(current.id())) {
            Optional<SettingDefinition<?>> link = dependency(current);
            if (link.isEmpty()) {
                return Optional.empty();
            }
            SettingDefinition<?> other = link.get();
            Optional<PlayerId> who = other.scope() == SettingScope.PLAYER ? player : Optional.empty();
            if (!Boolean.TRUE.equals(typed(other, who))) {
                return link;
            }
            current = other;
        }
        return Optional.empty();
    }

    private Optional<SettingDefinition<?>> dependency(SettingDefinition<?> definition) {
        Optional<SettingId> wanted = definition.enabledWhen();
        if (wanted.isEmpty()) {
            return Optional.empty();
        }
        SettingDefinition<?> other = definitions.get(wanted.get());
        String problem = null;
        if (other == null) {
            problem = "is not registered";
        } else if (!(other.type() instanceof SettingType.BooleanType)) {
            problem = "is not an on/off setting";
        } else if (other.scope() == SettingScope.PLAYER && definition.scope() == SettingScope.SERVER) {
            problem = "is a player preference, and a server setting cannot depend on one";
        } else if (circle(definition)) {
            problem = "depends on this setting again, directly or through others";
        }
        if (problem != null) {
            if (reportedDependency.add(definition.id() + ">" + wanted.get())) {
                log.warn("The setting " + definition.id() + " should be enabled only when " + wanted.get()
                        + " is on, but " + wanted.get() + " " + problem + ". " + definition.id() + " stays enabled.");
            }
            return Optional.empty();
        }
        return Optional.of(other);
    }

    private boolean circle(SettingDefinition<?> definition) {
        Set<SettingId> seen = new HashSet<>();
        Optional<SettingId> next = definition.enabledWhen();
        while (next.isPresent() && seen.add(next.get())) {
            if (next.get().equals(definition.id())) {
                return true;
            }
            SettingDefinition<?> step = definitions.get(next.get());
            next = step == null ? Optional.empty() : step.enabledWhen();
        }
        return false;
    }

    private <T> Result<Void> allowed(SettingDefinition<T> definition, T value) {
        String text = definition.type().format(value);
        Function<String, Result<Void>> own = rules.get(definition.id());
        Result<Void> ownAnswer = own == null ? Result.success() : own.apply(text);
        Function<String, Result<Void>> mods = modRules.get(definition.id());
        if (ownAnswer.isFailure() || mods == null || restore.get() != null) {
            return ownAnswer;
        }
        return mods.apply(text);
    }

    private <T> Result<Void> allowedDefault(SettingDefinition<T> definition) {
        return allowed(definition, definition.defaultValue());
    }

    private <T> Result<SettingSnapshot> writeText(
            SettingDefinition<T> definition, Optional<PlayerId> player, String text) {
        return checkScope(definition, player)
                .flatMap(ignored -> enabled(definition, player))
                .flatMap(ignored -> definition.type().parse(text))
                .flatMap(value -> allowed(definition, value).map(ignored -> value))
                .map(value -> store(definition, player, definition.type().format(value)));
    }

    private <T> Result<Void> writeValue(SettingDefinition<T> definition, Optional<PlayerId> player, T value) {
        return checkScope(definition, player)
                .flatMap(ignored -> enabled(definition, player))
                .flatMap(ignored -> definition.type().validate(value))
                .flatMap(valid -> allowed(definition, valid).map(ignored -> valid))
                .map(valid -> {
                    store(definition, player, definition.type().format(valid));
                    return null;
                });
    }

    private SettingSnapshot store(SettingDefinition<?> definition, Optional<PlayerId> player, String text) {
        putRaw(definition, player, Optional.of(text));
        return snapshotOf(definition, player);
    }

    /** Keeps a stored text or removes it; the one place a value reaches the store, so a restore can note the old one. */
    private void putRaw(SettingDefinition<?> definition, Optional<PlayerId> player, Optional<String> text) {
        Restore scope = restore.get();
        if (scope != null) {
            scope.before.putIfAbsent(new Touched(definition.id(), player), stored(definition, player));
        }
        String before = effective(definition, player);
        if (player.isPresent()) {
            if (text.isPresent()) {
                playerData.put(player.get(), PLAYER_KEY_PREFIX + definition.id(), text.get());
            } else {
                playerData.remove(player.get(), PLAYER_KEY_PREFIX + definition.id());
            }
        } else if (text.isPresent()) {
            store.put(definition.id(), text.get());
            store.flush();
        } else {
            store.remove(definition.id());
            store.flush();
        }
        reportedInvalid.remove(reportKey(definition.id(), player));
        changed(definition, player, before);
    }

    /** A setting a restore could not keep, because the end state broke the rule a mod put on it. */
    public record Refusal(SettingId id, Optional<PlayerId> player, Error error) {}

    private record Touched(SettingId id, Optional<PlayerId> player) {}

    private static final class Restore {
        final Map<Touched, Optional<String>> before = new LinkedHashMap<>();
    }

    /**
     * Runs a restore (a snapshot, a profile, a reset to defaults) in which settings are written in any order. Inside,
     * a setting whose switch is off may still be written and a mod's rule is not asked step by step; at the end the
     * rule judges the values the restore left. A setting whose end state breaks its rule goes back to what it was and
     * is returned, so the caller can name it. Permissions, types and ControlCore's own rules apply as always. Only
     * code inside ControlCore can call this: the mod API has no way in.
     */
    public List<Refusal> restoring(Runnable body) {
        if (restore.get() != null) {
            body.run();
            return List.of();
        }
        Restore scope = new Restore();
        restore.set(scope);
        try {
            body.run();
        } finally {
            restore.remove();
        }
        return judge(scope);
    }

    private List<Refusal> judge(Restore scope) {
        List<Refusal> refused = new ArrayList<>();
        Set<Touched> back = new HashSet<>();
        boolean again = true;
        while (again) {
            again = false;
            List<Map.Entry<Touched, Result<Void>>> broken = new ArrayList<>();
            for (Touched touched : scope.before.keySet()) {
                SettingDefinition<?> definition = definitions.get(touched.id());
                Function<String, Result<Void>> rule = modRules.get(touched.id());
                if (back.contains(touched)
                        || definition == null
                        || rule == null
                        || stored(definition, touched.player()).equals(scope.before.get(touched))) {
                    continue;
                }
                Result<Void> answer = rule.apply(effective(definition, touched.player()));
                if (answer.isFailure()) {
                    broken.add(Map.entry(touched, answer));
                }
            }
            for (Map.Entry<Touched, Result<Void>> entry : broken) {
                Touched touched = entry.getKey();
                putRaw(definitions.get(touched.id()), touched.player(), scope.before.get(touched));
                back.add(touched);
                refused.add(new Refusal(
                        touched.id(), touched.player(), entry.getValue().error()));
                again = true;
            }
        }
        return refused;
    }

    private void changed(SettingDefinition<?> definition, Optional<PlayerId> player, String before) {
        String after = effective(definition, player);
        if (!after.equals(before)) {
            HeldChanges.send(() -> outsideRestore(() ->
                    publisher.publish(new SettingChanged(definition.id(), definition.scope(), player, before, after))));
        }
    }

    /** A listener runs with the usual checks, whatever restore the change that told it belongs to. */
    private void outsideRestore(Runnable work) {
        Restore held = restore.get();
        restore.remove();
        try {
            work.run();
        } finally {
            if (held != null) {
                restore.set(held);
            }
        }
    }

    private static Result<Void> checkScope(SettingDefinition<?> definition, Optional<PlayerId> player) {
        if (definition.scope() == SettingScope.SERVER && player.isPresent()) {
            return Result.failure(Error.validation(
                    "Settings.WrongScope",
                    Text.key(
                                    "controlcore.errors.settings.server_not_preference",
                                    "{id} is a server setting, not a player preference.")
                            .with("id", definition.id())));
        }
        if (definition.scope() == SettingScope.PLAYER && player.isEmpty()) {
            return Result.failure(Error.validation(
                    "Settings.WrongScope",
                    Text.key(
                                    "controlcore.errors.settings.preference_not_server",
                                    "{id} is a player preference; each player sets their own.")
                            .with("id", definition.id())));
        }
        return Result.success();
    }

    private SettingSnapshot snapshotOf(SettingDefinition<?> definition, Optional<PlayerId> player) {
        boolean overridden = stored(definition, player)
                .map(text -> definition.type().parse(text).isSuccess())
                .orElse(false);
        return new SettingSnapshot(
                definition,
                effective(definition, player),
                overridden,
                SettingAccess.EDITABLE,
                disabledBy(definition, player));
    }

    private <T> String effective(SettingDefinition<T> definition, Optional<PlayerId> player) {
        return definition.type().format(typed(definition, player));
    }

    private <T> T typed(SettingDefinition<T> definition, Optional<PlayerId> player) {
        Optional<String> stored = stored(definition, player);
        if (stored.isEmpty()) {
            return definition.defaultValue();
        }
        Result<T> parsed = definition.type().parse(stored.get());
        if (parsed.isFailure()) {
            if (reportedInvalid.add(reportKey(definition.id(), player))) {
                log.warn("The stored value of " + definition.id()
                        + player.map(id -> " for player " + id).orElse("") + " is not a valid "
                        + definition.type().describe() + "; using the default " + definition.formattedDefault());
            }
            return definition.defaultValue();
        }
        return parsed.value();
    }

    private Optional<String> stored(SettingDefinition<?> definition, Optional<PlayerId> player) {
        if (definition.scope() == SettingScope.PLAYER) {
            return player.flatMap(id -> playerData.get(id, PLAYER_KEY_PREFIX + definition.id()));
        }
        return store.get(definition.id());
    }

    private static String reportKey(SettingId id, Optional<PlayerId> player) {
        return id + player.map(value -> "@" + value).orElse("");
    }

    private static String describe(SettingDefinition<?> definition) {
        return definition.scope().name().toLowerCase(Locale.ROOT) + " "
                + definition.type().describe();
    }

    private final class Handle<T> implements Setting<T> {

        private final SettingId id;
        private final Class<T> valueType;

        Handle(SettingId id, Class<T> valueType) {
            this.id = id;
            this.valueType = valueType;
        }

        @Override
        @SuppressWarnings("unchecked")
        public SettingDefinition<T> definition() {
            SettingDefinition<?> current = definitions.get(id);
            if (current == null || current.type().valueType() != valueType) {
                throw new IllegalStateException("Setting " + id + " is no longer registered");
            }
            return (SettingDefinition<T>) current;
        }

        @Override
        public T get() {
            return typed(definition(), Optional.empty());
        }

        @Override
        public T get(PlayerId player) {
            SettingDefinition<T> definition = definition();
            return typed(
                    definition, definition.scope() == SettingScope.PLAYER ? Optional.of(player) : Optional.empty());
        }

        @Override
        public Result<Void> set(T value) {
            return writeValue(definition(), Optional.empty(), value);
        }

        @Override
        public Result<Void> set(PlayerId player, T value) {
            return writeValue(definition(), Optional.of(player), value);
        }

        @Override
        public Result<Void> reset() {
            return SettingsRegistry.this.reset(id, Optional.empty()).map(snapshot -> null);
        }

        @Override
        public Result<Void> reset(PlayerId player) {
            return SettingsRegistry.this.reset(id, Optional.of(player)).map(snapshot -> null);
        }

        @Override
        public Subscription onChange(Consumer<? super SettingChanged> listener) {
            return events.subscribe(SettingChanged.class, event -> {
                if (event.id().equals(id)) {
                    listener.accept(event);
                }
            });
        }

        @Override
        public String toString() {
            return "Setting[" + id + "]";
        }
    }
}
