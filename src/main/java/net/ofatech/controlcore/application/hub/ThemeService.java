package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.ThemesApi;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.event.ThemeChosen;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.LookRegistrar;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ThemesApi.class)
public final class ThemeService implements ThemesApi {

    private static final String SLATE = "slate";
    private static final Pattern DEFINED = Pattern.compile("(?m)^@(\\w+) = ");
    private static final Pattern COMMENT = Pattern.compile("//[^\\n]*");
    /** A picture in the look's own folder; one that starts with ../ is Hytale's. */
    private static final Pattern OWN_PICTURE = Pattern.compile("\"(?!\\.\\./)([^\"\\n]+)\\.png\"");

    private final SettingsRegistry settings;
    private final LookRegistrar looks;
    private final EventPublisher publisher;
    private final Set<String> builtIn;
    private final Map<String, Theme> themes = new LinkedHashMap<>();
    // Looks of mods, by folder name. Two mods with the same look: the first by mod id shows, and the clash is listed.
    private final AddonTable<Theme> contenders;
    private final Map<String, Held> held = new LinkedHashMap<>();

    private record Held(Theme theme, Subscription handle) {}

    private Setting<String> choice;
    private Setting<String> standard;
    // A mod's look may be the default and arrive later, so the saved default is only read once all mods are set up.
    private String fallback = SLATE;
    private boolean started;

    private final ActingPlayers acting;

    public ThemeService(
            SettingsRegistry settings,
            LookRegistrar looks,
            EventPublisher publisher,
            ActingPlayers acting,
            ClashesService clashes) {
        this.contenders = clashes.table("controlcore:looks", Text.key("controlcore.themes.clash_table", "Looks"));
        this.acting = acting;
        this.settings = settings;
        this.looks = looks;
        this.publisher = publisher;
        addBuiltIn(SLATE, Text.key("controlcore.themes.slate", "Slate"));
        addBuiltIn("grimoire", Text.key("controlcore.themes.grimoire", "Grimoire"));
        addBuiltIn("blood-moon", Text.key("controlcore.themes.blood_moon", "Blood Moon"));
        addBuiltIn("azure", Text.key("controlcore.themes.azure", "Azure"));
        this.builtIn = Set.copyOf(themes.keySet());
        define();
        looks.follow(player -> of(player).id());
    }

    @Override
    public ThemesApi actingFor(PlayerId player) {
        return new ActingThemes(this, acting.of(player));
    }

    private void addBuiltIn(String id, Text name) {
        Theme theme = looks.load(id, name);
        looks.add(theme);
        themes.put(id, theme);
    }

    @Override
    public synchronized Result<Void> register(String modId, Theme theme) {
        Guard.notBlank(modId, "modId");
        Guard.notNull(theme, "theme");
        if (started) {
            return Result.failure(Error.unavailable(
                    "Themes.TooLate",
                    Text.key(
                                    "controlcore.errors.themes.too_late",
                                    "The look {id} came after the server started. Looks are added while mods are set up.")
                            .with("id", theme.id())));
        }
        // A look's folder is its id without the dashes, so two such ids would overwrite each other's files.
        String folder = theme.id().replace("-", "");
        if (builtIn.stream().anyMatch(id -> id.replace("-", "").equals(folder))) {
            return Result.failure(Error.conflict(
                    "Themes.Taken",
                    Text.key("controlcore.errors.themes.taken", "There already is a look {id}.")
                            .with("id", theme.id())));
        }
        Set<String> missing = new TreeSet<>(looks.kitNames());
        DEFINED.matcher(theme.kit())
                .results()
                .map((MatchResult name) -> name.group(1))
                .forEach(missing::remove);
        if (!missing.isEmpty()) {
            return Result.failure(Error.validation(
                    "Themes.IncompleteKit",
                    Text.key("controlcore.errors.themes.incomplete_kit", "The kit of the look {id} lacks: {names}.")
                            .with("id", theme.id(), "names", String.join(", ", missing))));
        }
        Set<String> pictures = missingPictures(theme);
        if (!pictures.isEmpty()) {
            return Result.failure(Error.validation(
                    "Themes.MissingPictures",
                    Text.key(
                                    "controlcore.errors.themes.missing_pictures",
                                    "The kit of the look {id} names pictures that did not come with it: {names}.")
                            .with("id", theme.id(), "names", String.join(", ", pictures))));
        }
        held.put(
                Guard.notBlank(modId, "modId").strip().toLowerCase(java.util.Locale.ROOT) + "|" + folder,
                new Held(theme, contenders.put(modId, folder, 0, theme)));
        show(folder);
        define();
        return Result.success();
    }

    /** Makes the look that shows for a folder the one that wins, and drops the one it replaces. */
    private void show(String folder) {
        themes.keySet()
                .removeIf(id -> !builtIn.contains(id) && id.replace("-", "").equals(folder));
        if (started) {
            // Hytale would resend the files to online players and tell all "asset reloaded"; wait for the next start.
            return;
        }
        contenders.find(folder).ifPresent(winner -> {
            looks.add(winner);
            themes.put(winner.id(), winner);
        });
    }

    /** Hytale finds {@code panel@2x.png} when a kit says {@code panel.png}, so either name will do. */
    private static Set<String> missingPictures(Theme theme) {
        Set<String> missing = new TreeSet<>();
        OWN_PICTURE
                .matcher(COMMENT.matcher(theme.kit()).replaceAll(""))
                .results()
                .forEach(picture -> {
                    String name = picture.group(1);
                    if (!theme.sprites().containsKey(name + ".png")
                            && !theme.sprites().containsKey(name + "@2x.png")) {
                        missing.add(name + ".png");
                    }
                });
        return missing;
    }

    @Override
    public synchronized void unregister(String id) {
        if (id == null || builtIn.contains(id) || !themes.containsKey(id)) {
            return;
        }
        // The call names no mod, so what goes is the look that shows; another mod's look with the same id takes over.
        String folder = id.replace("-", "");
        Theme winner = themes.get(id);
        held.entrySet().removeIf(entry -> {
            boolean shown = entry.getValue().theme() == winner;
            if (shown) {
                entry.getValue().handle().close();
            }
            return shown;
        });
        show(folder);
        define();
    }

    @Override
    public synchronized List<Theme> all() {
        return List.copyOf(themes.values());
    }

    @Override
    public synchronized Theme of(PlayerId player) {
        return themes.get(choice.get(Guard.notNull(player, "player")));
    }

    @Override
    public Result<Void> choose(PlayerId player, String id) {
        return choice.set(Guard.notNull(player, "player"), id);
    }

    @Override
    public synchronized Theme serverDefault() {
        return themes.getOrDefault(fallback, themes.get(SLATE));
    }

    @Override
    public Result<Void> setServerDefault(String id) {
        return standard.set(id);
    }

    synchronized void serverStarted() {
        started = true;
        readDefault();
    }

    void settingChanged(SettingChanged event) {
        if (event.id().equals(standard.definition().id())) {
            readDefault();
        } else if (event.id().equals(choice.definition().id())) {
            event.player()
                    .ifPresent(player ->
                            publisher.publish(new ThemeChosen(player, of(player).id())));
        }
    }

    private synchronized void readDefault() {
        fallback = standard.get();
        define();
    }

    private void define() {
        SettingType<String> type = SettingType.choice(themes.keySet().toArray(String[]::new));
        standard = settings.register(SettingDefinition.server("controlcore", "default-theme", type, SLATE)
                        .named(Text.key("controlcore.settings.default_theme.name", "Default look"))
                        .describedAs(Text.key(
                                "controlcore.settings.default_theme.desc",
                                "The look of players who did not choose one."))
                        .optionsKey("controlcore.themes"))
                .value();
        choice = settings.register(SettingDefinition.player(
                                "controlcore", "theme", type, serverDefault().id())
                        .named(Text.key("controlcore.settings.theme.name", "Look"))
                        .describedAs(Text.key(
                                "controlcore.settings.theme.desc", "The colours and frames of ControlCore's pages."))
                        .optionsKey("controlcore.themes"))
                .value();
    }
}
