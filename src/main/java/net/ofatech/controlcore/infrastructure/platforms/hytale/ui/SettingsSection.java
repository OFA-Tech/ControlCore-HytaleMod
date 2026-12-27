package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.BiFunction;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import net.ofatech.controlcore.application.settings.GatedSettingsEditor;
import net.ofatech.controlcore.application.settings.LayeredEditor;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.serverconfig.WorldStatus;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSearch;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

final class SettingsSection {

    enum Kind {
        KEYS,
        TEXT,
        INTEGER,
        DECIMAL,
        COLOR,
        LIST,
        TOGGLE,
        CHOICE,
        INFO
    }

    sealed interface Entry permits Heading, Row, LayerRow {}

    record Heading(String text) implements Entry {}

    record Row(Kind kind, SettingSnapshot snapshot, Optional<SettingSnapshot> color) implements Entry {

        Row(Kind kind, SettingSnapshot snapshot) {
            this(kind, snapshot, Optional.empty());
        }

        SettingId id() {
            return snapshot.id();
        }
    }

    /** One layer of a layered setting an admin can change; {@code world} is empty for the server default. */
    record LayerRow(SettingSnapshot snapshot, String world, Optional<String> value, boolean unknown, boolean invalid)
            implements Entry {

        SettingId id() {
            return snapshot.id();
        }
    }

    private final SettingsEditor settings;
    private final SettingScope scope;
    private final Optional<PlayerId> player;
    private final String emptyText;
    private final boolean keys;
    private final Translator tr;
    private final BooleanSupplier allKeys;
    private final Optional<PlayerId> viewer;
    private List<String> worlds = List.of();

    SettingsSection(
            SettingsEditor settings, SettingScope scope, Optional<PlayerId> player, String emptyText, Translator tr) {
        this(settings, scope, player, emptyText, false, tr, () -> false);
    }

    private SettingsSection(
            SettingsEditor settings,
            SettingScope scope,
            Optional<PlayerId> player,
            String emptyText,
            boolean keys,
            Translator tr,
            BooleanSupplier allKeys) {
        this.settings = settings;
        this.scope = scope;
        this.player = scope == SettingScope.PLAYER ? player : Optional.empty();
        this.emptyText = emptyText;
        this.keys = keys;
        this.tr = tr;
        this.allKeys = allKeys;
        this.viewer = player;
    }

    /** The loaded worlds, each of which can be given its own default. */
    SettingsSection worlds(List<String> loaded) {
        worlds = List.copyOf(loaded);
        return this;
    }

    static SettingsSection keymaps(
            SettingsEditor keymaps,
            SettingScope scope,
            Optional<PlayerId> player,
            String emptyText,
            Translator tr,
            BooleanSupplier allKeys) {
        return new SettingsSection(keymaps, scope, player, emptyText, true, tr, allKeys);
    }

    String placeholder(SettingSnapshot snapshot) {
        return tr.translate(snapshot.definition().type().describeText());
    }

    boolean keys() {
        return keys;
    }

    String name(SettingSnapshot snapshot) {
        return tr.translate(snapshot.definition().nameText());
    }

    String category(SettingSnapshot snapshot) {
        return snapshot.definition().heading(tr);
    }

    String option(SettingSnapshot snapshot, String option) {
        return tr.translate(snapshot.definition().optionText(option));
    }

    String description(SettingSnapshot snapshot) {
        SettingDefinition<?> definition = snapshot.definition();
        String text = SettingSearch.description(snapshot, tr, keys);
        String details = snapshot.disabledBy().isPresent()
                ? tr.t(
                        "controlcore.panel.row_disabled",
                        "name",
                        tr.translate(snapshot.disabledBy().get().nameText()))
                : snapshot.access() == SettingAccess.READ_ONLY
                        ? tr.t("controlcore.panel.row_read_only")
                        : tr.t(
                                "controlcore.panel.row_default",
                                "value",
                                keys ? definition.formattedDefault() : shown(definition.formattedDefault(), snapshot));
        String source = layerText(snapshot);
        details = source.isEmpty() ? details : details + " · " + source;
        return text.isBlank() ? details : text + " · " + details;
    }

    /** Where the value of a layered setting comes from, shown beside the value, or empty when there is none. */
    private String layerText(SettingSnapshot snapshot) {
        if (!(settings instanceof LayeredEditor layered)
                || !snapshot.definition().isLayered()) {
            return "";
        }
        return layered.source(snapshot.id(), player)
                .map(read -> switch (read.layer()) {
                    case PLAYER -> tr.t("controlcore.panel.layer.yours");
                    case WORLD ->
                        tr.t(
                                "controlcore.panel.layer.world",
                                "world",
                                read.world().orElse(""));
                    case SERVER -> tr.t("controlcore.panel.layer.server_default");
                    case DEFAULT -> "";
                })
                .orElse("");
    }

    SettingScope scope() {
        return scope;
    }

    List<Entry> entries() {
        List<SettingSnapshot> snapshots = settings.snapshot(scope, player);
        List<Entry> entries = new ArrayList<>();
        if (snapshots.isEmpty()) {
            entries.add(new Heading(
                    settings instanceof GatedSettingsEditor gated
                            ? gated.closed().map(tr::translate).orElse(emptyText)
                            : emptyText));
            addLayers(entries);
            return entries;
        }
        Map<SettingId, SettingSnapshot> byId = new HashMap<>();
        snapshots.forEach(snapshot -> byId.put(snapshot.id(), snapshot));
        Set<SettingId> shownInline = new HashSet<>();
        snapshots.forEach(snapshot -> inlineColor(snapshot, byId).ifPresent(color -> shownInline.add(color.id())));
        String category = null;
        for (SettingSnapshot snapshot : snapshots) {
            if (shownInline.contains(snapshot.id())) {
                continue;
            }
            if (!snapshot.definition().heading().equals(category)) {
                category = snapshot.definition().heading();
                entries.add(new Heading(category(snapshot)));
            }
            entries.add(new Row(kind(snapshot), snapshot, inlineColor(snapshot, byId)));
        }
        addLayers(entries);
        return entries;
    }

    private Optional<LayeredEditor.Layers> layers() {
        return settings instanceof LayeredEditor layered ? layered.layers() : Optional.empty();
    }

    private void addLayers(List<Entry> entries) {
        Optional<LayeredEditor.Layers> layers = layers();
        if (scope != SettingScope.SERVER || keys || layers.isEmpty()) {
            return;
        }
        for (SettingSnapshot snapshot : settings.snapshot(SettingScope.PLAYER, viewer)) {
            if (!snapshot.definition().isLayered()) {
                continue;
            }
            entries.add(new Heading(tr.t("controlcore.panel.layer.heading", "name", name(snapshot))));
            entries.add(layerRow(snapshot, "", layers.get().serverDefault(snapshot.id())));
            Map<String, String> values = layers.get().worldValues(snapshot.id());
            Set<String> names = new TreeSet<>(worlds);
            names.addAll(values.keySet());
            names.forEach(world -> entries.add(layerRow(snapshot, world, Optional.ofNullable(values.get(world)))));
        }
    }

    private LayerRow layerRow(SettingSnapshot snapshot, String world, Optional<String> value) {
        return new LayerRow(
                snapshot,
                world,
                value,
                !world.isEmpty() && !worlds.isEmpty() && !worlds.contains(world),
                value.filter(text -> snapshot.definition().type().parse(text).isFailure())
                        .isPresent());
    }

    Result<SettingSnapshot> saveLayer(String idText, String world, String value) {
        String text = value == null ? "" : value;
        return onLayers(
                idText,
                (layers, id) -> world == null || world.isBlank()
                        ? layers.writeServerDefault(id, text)
                        : layers.writeWorld(id, world, text));
    }

    Result<SettingSnapshot> resetLayer(String idText, String world) {
        return onLayers(
                idText,
                (layers, id) -> world == null || world.isBlank()
                        ? layers.resetServerDefault(id)
                        : layers.resetWorld(id, world));
    }

    /** Asks for the layers at press time, so a right removed after the screen opened counts. */
    private Result<SettingSnapshot> onLayers(
            String idText, BiFunction<LayeredEditor.Layers, SettingId, Result<SettingSnapshot>> change) {
        return id(idText)
                .flatMap(id -> layers().map(layers -> change.apply(layers, id))
                        .orElseGet(() -> Result.failure(Error.forbidden(
                                "Settings.Forbidden",
                                Text.key(
                                        "controlcore.errors.settings.forbidden_layer",
                                        "Only admins can change world or server defaults.")))));
    }

    /** One setting on its own; empty if this section does not have it or the viewer may not see it. */
    Optional<Row> row(SettingId id) {
        return settings.read(id, player)
                .fold(Optional::of, error -> Optional.<SettingSnapshot>empty())
                .filter(snapshot -> snapshot.definition().scope() == scope)
                .map(snapshot -> new Row(kind(snapshot), snapshot));
    }

    private static Optional<SettingSnapshot> inlineColor(
            SettingSnapshot snapshot, Map<SettingId, SettingSnapshot> byId) {
        if (kindOf(snapshot) != Kind.TEXT) {
            return Optional.empty();
        }
        return snapshot.definition().colorSetting().map(byId::get).filter(color -> kindOf(color) == Kind.COLOR);
    }

    static List<String> items(SettingSnapshot snapshot) {
        return snapshot.definition().type() instanceof SettingType.TextListType list
                ? list.parse(snapshot.value()).orElse(List.of())
                : List.of();
    }

    Result<SettingSnapshot> addItem(SettingSnapshot snapshot, String item) {
        List<String> items = new ArrayList<>(items(snapshot));
        items.add(item == null ? "" : item.strip());
        return save(snapshot.id().toString(), String.join(SettingType.TextListType.SEPARATOR + " ", items));
    }

    Result<SettingSnapshot> removeItem(SettingSnapshot snapshot, int index) {
        List<String> items = new ArrayList<>(items(snapshot));
        if (index >= 0 && index < items.size()) {
            items.remove(index);
        }
        return save(snapshot.id().toString(), String.join(SettingType.TextListType.SEPARATOR + " ", items));
    }

    Result<SettingSnapshot> save(String idText, String value) {
        return id(idText).flatMap(id -> settings.write(id, player, value == null ? "" : value));
    }

    Result<SettingSnapshot> check(String idText, Boolean checked) {
        if (checked == null) {
            return Result.failure(Error.validation(
                    "ControlPanel.MissingValue",
                    Text.key("controlcore.errors.controlpanel.missing_value", "The check box sent no value.")));
        }
        return save(idText, checked.toString());
    }

    Result<SettingSnapshot> reset(String idText) {
        return id(idText).flatMap(id -> settings.reset(id, player));
    }

    Result<SettingSnapshot> current(SettingId id) {
        return settings.read(id, player);
    }

    Subscription listen(Consumer<? super SettingChanged> listener) {
        return settings.onAnyChange(listener);
    }

    boolean concerns(SettingChanged change) {
        boolean serverKeysAreThePlayersDefaults =
                keys && scope == SettingScope.PLAYER && change.scope() == SettingScope.SERVER;
        if (serverKeysAreThePlayersDefaults) {
            return true;
        }
        return change.scope() == scope
                && (scope == SettingScope.SERVER || change.player().equals(player));
    }

    Kind kind(SettingSnapshot snapshot) {
        Kind kind = kindOf(snapshot);
        return keys && kind == Kind.TEXT ? Kind.KEYS : kind;
    }

    static Kind kindOf(SettingSnapshot snapshot) {
        if (snapshot.access() == SettingAccess.READ_ONLY
                || snapshot.disabledBy().isPresent()) {
            return Kind.INFO;
        }
        return switch (snapshot.definition().type()) {
            case SettingType.BooleanType _ -> Kind.TOGGLE;
            case SettingType.ChoiceType _ -> Kind.CHOICE;
            case SettingType.ColorType _ -> Kind.COLOR;
            case SettingType.TextListType _ -> Kind.LIST;
            case SettingType.IntegerType number when Slider.fits(number.min(), number.max()) -> Kind.INTEGER;
            case SettingType.DecimalType number when Slider.fits(number.min(), number.max()) -> Kind.DECIMAL;
            default -> Kind.TEXT;
        };
    }

    record Slider(double min, double max, double step) {

        static final double MAX_SPAN = 1_000_000;

        static boolean fits(double min, double max) {
            return Double.isFinite(min) && Double.isFinite(max) && max > min && max - min <= MAX_SPAN;
        }

        static Slider of(SettingSnapshot snapshot) {
            return switch (snapshot.definition().type()) {
                case SettingType.IntegerType number -> new Slider(number.min(), number.max(), 1);
                case SettingType.DecimalType number ->
                    new Slider(number.min(), number.max(), niceStep((number.max() - number.min()) / 100));
                default -> throw new IllegalArgumentException("Not a number setting: " + snapshot.id());
            };
        }

        double position(String value) {
            try {
                return Math.clamp(Double.parseDouble(value.strip()), min, max);
            } catch (NumberFormatException e) {
                return min;
            }
        }

        String text(double position, boolean whole) {
            double value = Math.clamp(position, min, max);
            if (whole) {
                return Long.toString(Math.round(value));
            }
            double stepped = Math.round(value / step) * step;
            return java.math.BigDecimal.valueOf(Math.clamp(stepped, min, max))
                    .setScale(decimals(step), java.math.RoundingMode.HALF_UP)
                    .stripTrailingZeros()
                    .toPlainString();
        }

        static double niceStep(double raw) {
            if (!(raw > 0)) {
                return 0.01;
            }
            double power = Math.pow(10, Math.floor(Math.log10(raw)));
            double scaled = raw / power;
            double nice = scaled <= 1 ? 1 : scaled <= 2 ? 2 : scaled <= 5 ? 5 : 10;
            return nice * power;
        }

        private static int decimals(double step) {
            return Math.max(
                    0, java.math.BigDecimal.valueOf(step).stripTrailingZeros().scale());
        }
    }

    String saved(SettingSnapshot snapshot) {
        String key = snapshot.overridden() ? "controlcore.panel.saved" : "controlcore.panel.saved_default";
        if (snapshot.access() == SettingAccess.APPLIES_AFTER_RESTART) {
            key += "_restart";
        }
        return tr.t(key, "name", name(snapshot), "value", shown(snapshot.value(), snapshot));
    }

    String shownValue(SettingSnapshot snapshot) {
        return WorldStatus.decode(snapshot.value())
                .map(status -> status.describe(tr))
                .orElseGet(() -> shown(snapshot.value(), snapshot));
    }

    String changedElsewhere(SettingSnapshot snapshot) {
        return tr.t(
                snapshot.overridden()
                        ? "controlcore.panel.changed_elsewhere"
                        : "controlcore.panel.changed_elsewhere_default",
                "name",
                name(snapshot),
                "value",
                shown(snapshot.value(), snapshot));
    }

    Translator translator() {
        return tr;
    }

    boolean allKeys() {
        return allKeys.getAsBoolean();
    }

    String error(Error error) {
        return tr.error(error);
    }

    static List<String> options(SettingSnapshot snapshot) {
        return snapshot.definition().type() instanceof SettingType.ChoiceType choice ? choice.options() : List.of();
    }

    private String shown(String value, SettingSnapshot snapshot) {
        if (value.isEmpty()) {
            return tr.t("controlcore.settings.empty");
        }
        return snapshot.definition().type() instanceof SettingType.ChoiceType ? option(snapshot, value) : value;
    }

    private static Result<SettingId> id(String text) {
        return SettingId.parse(text);
    }
}
