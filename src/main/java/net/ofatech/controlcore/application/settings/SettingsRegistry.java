package net.ofatech.controlcore.application.settings;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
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
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.api.SettingRule;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.text.CommonErrors;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.SettingLayerChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.LayeredRead;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.LayerValues;
import net.ofatech.controlcore.domain.ports.config.SettingLayers;
import net.ofatech.controlcore.domain.ports.config.SettingStore;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class SettingsRegistry implements SettingsEditor, LayeredEditor, LayeredEditor.Layers {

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
    private final PlayerWorlds worlds;
    private final Players players;
    private final SettingLayers layers;

    public SettingsRegistry(
            SettingStore store,
            PlayerData playerData,
            EventPublisher publisher,
            ControlCoreEvents events,
            Log log,
            ModNames modNames,
            PlayerWorlds worlds,
            Players players,
            SettingLayers layers) {
        this.store = store;
        this.playerData = playerData;
        this.publisher = publisher;
        this.events = events;
        this.log = log;
        this.modNames = modNames;
        this.worlds = worlds;
        this.players = players;
        this.layers = layers;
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

    /** The effective value of one layered setting and where it comes from. */
    public Result<LayeredRead> readLayers(SettingId id, Optional<PlayerId> player, Optional<String> world) {
        return find(id).map(definition -> readLayers(definition, player, world));
    }

    @Override
    public Optional<LayeredEditor.Layers> layers() {
        return Optional.of(this);
    }

    @Override
    public Optional<LayeredRead> source(SettingId id, Optional<PlayerId> player) {
        return find(id).fold(Optional::of, error -> Optional.<SettingDefinition<?>>empty())
                .filter(definition -> definition.isLayered() && player.isPresent())
                .map(definition -> readLayers(definition, player, Optional.empty()));
    }

    @Override
    public Optional<String> serverDefault(SettingId id) {
        return Optional.ofNullable(layers.all().get(id)).flatMap(LayerValues::server);
    }

    @Override
    public Map<String, String> worldValues(SettingId id) {
        return Optional.ofNullable(layers.all().get(id)).map(LayerValues::world).orElse(Map.of());
    }

    public Map<SettingId, LayerValues> storedLayers() {
        return layers.all();
    }

    public boolean layersUnreadable() {
        return !layers.problems().isEmpty();
    }

    private LayeredRead readLayers(SettingDefinition<?> definition, Optional<PlayerId> player, Optional<String> world) {
        Optional<String> consulted = Optional.empty();
        String worldName = "";
        if (player.isPresent()) {
            PlayerId p = player.get();
            worldName = world.filter(w -> !w.isEmpty()).orElseGet(() -> worldOf(p));
            if (!worldName.isEmpty()) {
                consulted = Optional.of(worldName);
            }
        }
        String reported = worldName;
        Optional<Map.Entry<SettingLayer, String>> source = sourceOf(definition, player, () -> reported);
        String value = source.map(Map.Entry::getValue).orElseGet(() -> effective(definition, player, Optional.empty()));
        SettingLayer layer = source.map(Map.Entry::getKey).orElse(SettingLayer.DEFAULT);
        return new LayeredRead(definition.id(), value, layer, consulted);
    }

    @Override
    public Subscription onAnyChange(Consumer<? super SettingChanged> listener) {
        return events.subscribe(SettingChanged.class, listener);
    }

    /** Listens to world and server layer changes until the returned subscription is closed. */
    public Subscription onLayerChange(Consumer<? super SettingLayerChanged> listener) {
        return events.subscribe(SettingLayerChanged.class, listener);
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

    /** Parses and validates the text, and returns it formatted the way the store keeps it. */
    private Result<String> parseAndAllow(SettingDefinition<Object> definition, String text) {
        return definition
                .type()
                .parse(text)
                .flatMap(value -> allowed(definition, value)
                        .map(ignored -> definition.type().format(value)));
    }

    /** Stores a value in the world layer of one layered player setting, for every player in that world. */
    @Override
    public Result<SettingSnapshot> writeWorld(SettingId id, String world, String text) {
        return find(id).flatMap(definition -> writeWorldOf(definition, world, text));
    }

    @SuppressWarnings("unchecked")
    private Result<SettingSnapshot> writeWorldOf(SettingDefinition<?> definition, String world, String text) {
        SettingDefinition<Object> def = (SettingDefinition<Object>) definition;
        Result<Void> checks = requireLayered(def)
                .flatMap(ignored -> blankWorld(world))
                .flatMap(ignored -> enabled(def, Optional.empty()));
        if (checks.isFailure()) {
            return Result.failure(checks.error());
        }
        Result<String> parsed = parseAndAllow(def, text);
        if (parsed.isFailure()) {
            return Result.failure(parsed.error());
        }
        return storeWorld(def, world, parsed.value());
    }

    /** Removes the world layer of one layered player setting for one world. */
    @Override
    public Result<SettingSnapshot> resetWorld(SettingId id, String world) {
        return find(id).flatMap(definition -> resetWorldOf(definition, world));
    }

    @SuppressWarnings("unchecked")
    private Result<SettingSnapshot> resetWorldOf(SettingDefinition<?> definition, String world) {
        SettingDefinition<Object> def = (SettingDefinition<Object>) definition;
        Result<Void> checks = requireLayered(def)
                .flatMap(ignored -> blankWorld(world))
                .flatMap(ignored -> enabled(def, Optional.empty()))
                .flatMap(ignored -> allowedDefault(def));
        if (checks.isFailure()) {
            return Result.failure(checks.error());
        }
        return storeResetWorld(def, world);
    }

    /** Stores the server default of one layered player setting. */
    @Override
    public Result<SettingSnapshot> writeServerDefault(SettingId id, String text) {
        return find(id).flatMap(definition -> writeServerDefaultOf(definition, text));
    }

    @SuppressWarnings("unchecked")
    private Result<SettingSnapshot> writeServerDefaultOf(SettingDefinition<?> definition, String text) {
        SettingDefinition<Object> def = (SettingDefinition<Object>) definition;
        Result<Void> checks = requireLayered(def).flatMap(ignored -> enabled(def, Optional.empty()));
        if (checks.isFailure()) {
            return Result.failure(checks.error());
        }
        Result<String> parsed = parseAndAllow(def, text);
        if (parsed.isFailure()) {
            return Result.failure(parsed.error());
        }
        return storeServerDefault(def, parsed.value());
    }

    /** Removes the server default of one layered player setting. */
    @Override
    public Result<SettingSnapshot> resetServerDefault(SettingId id) {
        return find(id).flatMap(definition -> resetServerDefaultOf(definition));
    }

    @SuppressWarnings("unchecked")
    private Result<SettingSnapshot> resetServerDefaultOf(SettingDefinition<?> definition) {
        SettingDefinition<Object> def = (SettingDefinition<Object>) definition;
        Result<Void> checks = requireLayered(def)
                .flatMap(ignored -> enabled(def, Optional.empty()))
                .flatMap(ignored -> allowedDefault(def));
        if (checks.isFailure()) {
            return Result.failure(checks.error());
        }
        return storeResetServerDefault(def);
    }

    private Result<SettingSnapshot> storeWorld(SettingDefinition<Object> definition, String world, String text) {
        Map<PlayerId, String> before = beforeForAffectedPlayers(definition, world);
        Optional<String> beforeLayer = storedLayer(definition, SettingLayer.WORLD, world);
        boolean ok = putRawLayer(definition, SettingLayer.WORLD, world, Optional.of(text));
        if (!ok) {
            return Result.failure(CommonErrors.notSaved());
        }
        notifyAffectedPlayers(definition, world, before);
        publishLayerChanged(
                definition, SettingLayer.WORLD, Optional.of(world), Optional.empty(), beforeLayer, Optional.of(text));
        return Result.success(new SettingSnapshot(definition, text, true));
    }

    private Result<SettingSnapshot> storeResetWorld(SettingDefinition<?> definition, String world) {
        Map<PlayerId, String> before = beforeForAffectedPlayers(definition, world);
        Optional<String> beforeLayer = storedLayer(definition, SettingLayer.WORLD, world);
        boolean ok = putRawLayer(definition, SettingLayer.WORLD, world, Optional.empty());
        if (!ok) {
            return Result.failure(CommonErrors.notSaved());
        }
        notifyAffectedPlayers(definition, world, before);
        publishLayerChanged(
                definition, SettingLayer.WORLD, Optional.of(world), Optional.empty(), beforeLayer, Optional.empty());
        return Result.success(snapshotOf(definition, Optional.empty(), Optional.of(world)));
    }

    private Result<SettingSnapshot> storeServerDefault(SettingDefinition<?> definition, String text) {
        Map<PlayerId, String> before = beforeForAffectedPlayers(definition, null);
        Optional<String> beforeLayer = storedLayer(definition, SettingLayer.SERVER, null);
        boolean ok = putRawLayer(definition, SettingLayer.SERVER, null, Optional.of(text));
        if (!ok) {
            return Result.failure(CommonErrors.notSaved());
        }
        notifyAffectedPlayers(definition, null, before);
        publishLayerChanged(
                definition, SettingLayer.SERVER, Optional.empty(), Optional.empty(), beforeLayer, Optional.of(text));
        return Result.success(new SettingSnapshot(definition, text, true));
    }

    private Result<SettingSnapshot> storeResetServerDefault(SettingDefinition<?> definition) {
        Map<PlayerId, String> before = beforeForAffectedPlayers(definition, null);
        Optional<String> beforeLayer = storedLayer(definition, SettingLayer.SERVER, null);
        boolean ok = putRawLayer(definition, SettingLayer.SERVER, null, Optional.empty());
        if (!ok) {
            return Result.failure(CommonErrors.notSaved());
        }
        notifyAffectedPlayers(definition, null, before);
        publishLayerChanged(
                definition, SettingLayer.SERVER, Optional.empty(), Optional.empty(), beforeLayer, Optional.empty());
        return Result.success(snapshotOf(definition, Optional.empty(), Optional.empty()));
    }

    private Result<Void> requireLayered(SettingDefinition<?> definition) {
        if (definition.scope() == SettingScope.PLAYER && definition.isLayered()) {
            return Result.success();
        }
        return Result.failure(Error.validation(
                "Settings.NotLayered",
                Text.key("controlcore.errors.settings.not_layered", "{id} has no layers.")
                        .with("id", definition.id())));
    }

    private Result<Void> blankWorld(String world) {
        if (world == null || world.isBlank()) {
            return Result.failure(Error.validation(
                    "Settings.BlankWorld", Text.key("controlcore.errors.settings.blank_world", "Give a world name.")));
        }
        return Result.success();
    }

    /** The effective value each player who might be affected currently has, before the change. */
    private Map<PlayerId, String> beforeForAffectedPlayers(SettingDefinition<?> definition, String world) {
        Map<PlayerId, String> before = new HashMap<>();
        for (PlayerId player : affectedPlayers(definition, world)) {
            before.put(player, effective(definition, Optional.of(player)));
        }
        return before;
    }

    private void notifyAffectedPlayers(SettingDefinition<?> definition, String world, Map<PlayerId, String> before) {
        for (Map.Entry<PlayerId, String> entry : before.entrySet()) {
            String after = effective(definition, Optional.of(entry.getKey()));
            if (!after.equals(entry.getValue())) {
                HeldChanges.send(() -> outsideRestore(() -> publisher.publish(new SettingChanged(
                        definition.id(), SettingScope.PLAYER, Optional.of(entry.getKey()), entry.getValue(), after))));
            }
        }
    }

    private void publishLayerChanged(
            SettingDefinition<?> definition,
            SettingLayer layer,
            Optional<String> world,
            Optional<PlayerId> player,
            Optional<String> before,
            Optional<String> after) {
        if (!before.equals(after)) {
            HeldChanges.send(() -> outsideRestore(() -> publisher.publish(new SettingLayerChanged(
                    definition.id(),
                    layer,
                    world,
                    player,
                    before.orElse(""),
                    after.orElse(""),
                    before.isPresent(),
                    after.isPresent()))));
        }
    }

    /** The players online who could feel a layer change: in that world, or all of them for the server default. */
    private List<PlayerId> affectedPlayers(SettingDefinition<?> definition, String world) {
        List<PlayerId> affected = new ArrayList<>();
        for (PlayerInfo info : players.online()) {
            if (world == null || worldOf(info.id()).equals(world)) {
                affected.add(info.id());
            }
        }
        return affected;
    }

    private boolean putRawLayer(
            SettingDefinition<?> definition, SettingLayer layer, String world, Optional<String> text) {
        Restore scope = restore.get();
        if (scope != null) {
            scope.before.putIfAbsent(
                    new Touched(definition.id(), Optional.empty(), Optional.of(layer), Optional.ofNullable(world)),
                    storedLayer(definition, layer, world));
        }
        boolean changed;
        if (text.isPresent()) {
            changed = layers.put(definition.id(), layer, world, text.get());
        } else {
            changed = layers.remove(definition.id(), layer, world);
        }
        return changed;
    }

    private Optional<String> storedLayer(SettingDefinition<?> definition, SettingLayer layer, String world) {
        return layers.get(definition.id(), layer, world);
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
            if (!Boolean.TRUE.equals(typed(other, who, Optional.empty()))) {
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
            scope.before.putIfAbsent(
                    new Touched(definition.id(), player, Optional.empty(), Optional.empty()),
                    stored(definition, player));
        }
        Optional<String> beforeText = stored(definition, player);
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
        reportedInvalid.removeIf(key -> key.startsWith(reportKey(definition.id(), player) + "#"));
        changed(definition, player, before);
        if (definition.isLayered() && player.isPresent()) {
            publishLayerChanged(
                    definition, SettingLayer.PLAYER, Optional.of(worldOf(player.get())), player, beforeText, text);
        }
    }

    /** A setting a restore could not keep, because the end state broke the rule a mod put on it. */
    public record Refusal(SettingId id, Optional<PlayerId> player, Error error) {}

    private record Touched(
            SettingId id, Optional<PlayerId> player, Optional<SettingLayer> layer, Optional<String> world) {}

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
                Optional<String> current;
                if (definition == null) {
                    current = Optional.empty();
                } else if (touched.layer().isPresent()) {
                    current = storedLayer(
                            definition, touched.layer().get(), touched.world().orElse(null));
                } else {
                    current = stored(definition, touched.player());
                }
                if (back.contains(touched)
                        || definition == null
                        || rule == null
                        || current.equals(scope.before.get(touched))) {
                    continue;
                }
                // A layer is judged by what it holds, not by what some player or the console would see.
                String value = touched.layer().isPresent() && current.isPresent()
                        ? current.get()
                        : effective(definition, touched.player(), Optional.empty());
                Result<Void> answer = rule.apply(value);
                if (answer.isFailure()) {
                    broken.add(Map.entry(touched, answer));
                }
            }
            for (Map.Entry<Touched, Result<Void>> entry : broken) {
                Touched touched = entry.getKey();
                SettingDefinition<?> definition = definitions.get(touched.id());
                Error error = entry.getValue().error();
                if (touched.layer().isPresent()) {
                    if (!undoLayer(definition, touched, scope.before.get(touched))) {
                        error = Error.failure(
                                "Settings.LayerUndoFailed",
                                Text.key(
                                        "controlcore.errors.settings.layer_undo_failed",
                                        "A rule refused this value, and the previous layer could not be saved."));
                    }
                } else {
                    putRaw(definition, touched.player(), scope.before.get(touched));
                }
                back.add(touched);
                refused.add(new Refusal(touched.id(), touched.player(), error));
                again = true;
            }
        }
        return refused;
    }

    private boolean undoLayer(SettingDefinition<?> definition, Touched touched, Optional<String> old) {
        SettingLayer layer = touched.layer().orElseThrow();
        String world = touched.world().orElse(null);
        Map<PlayerId, String> before = beforeForAffectedPlayers(definition, world);
        Optional<String> had = storedLayer(definition, layer, world);
        if (!putRawLayer(definition, layer, world, old)) {
            log.warn("Could not put the " + layer + " value of " + definition.id() + " back after a restore");
            return false;
        }
        notifyAffectedPlayers(definition, world, before);
        publishLayerChanged(definition, layer, touched.world(), Optional.empty(), had, old);
        return true;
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
        return snapshotOf(definition, player, Optional.empty());
    }

    private SettingSnapshot snapshotOf(
            SettingDefinition<?> definition, Optional<PlayerId> player, Optional<String> world) {
        Optional<String> stored = stored(definition, player);
        boolean overridden =
                stored.isPresent() && definition.type().parse(stored.get()).isSuccess();
        return new SettingSnapshot(
                definition,
                effective(definition, player, world),
                overridden,
                SettingAccess.EDITABLE,
                disabledBy(definition, player));
    }

    private <T> String effective(SettingDefinition<T> definition, Optional<PlayerId> player) {
        return effective(definition, player, Optional.empty());
    }

    private <T> String effective(SettingDefinition<T> definition, Optional<PlayerId> player, Optional<String> world) {
        return definition.type().format(typed(definition, player, world));
    }

    private <T> T typed(SettingDefinition<T> definition, Optional<PlayerId> player, Optional<String> world) {
        if (definition.isLayered()) {
            Supplier<String> worldName =
                    () -> player.map(id -> world.orElseGet(() -> worldOf(id))).orElse("");
            return sourceOf(definition, player, worldName)
                    .map(source -> definition.type().parse(source.getValue()).value())
                    .orElseGet(definition::defaultValue);
        }
        Optional<String> stored = stored(definition, player);
        if (stored.isEmpty()) {
            return definition.defaultValue();
        }
        Result<T> parsed = definition.type().parse(stored.get());
        if (parsed.isSuccess()) {
            return parsed.value();
        }
        reportInvalid(definition, player, Optional.empty(), stored.get());
        return definition.defaultValue();
    }

    /** The value kept for this player, or for the server; never one of the other layers. */
    private Optional<String> stored(SettingDefinition<?> definition, Optional<PlayerId> player) {
        if (definition.scope() == SettingScope.PLAYER) {
            return player.flatMap(id -> playerData.get(id, PLAYER_KEY_PREFIX + definition.id()));
        }
        return store.get(definition.id());
    }
    /** The first layer that holds a valid value for one player in one world, or empty when the default wins.
     *  A stored value that no longer validates is skipped to the next layer and logged once, but kept in the file. */
    private Optional<Map.Entry<SettingLayer, String>> sourceOf(
            SettingDefinition<?> definition, Optional<PlayerId> player, Supplier<String> world) {
        if (definition.isLayered() && player.isPresent()) {
            PlayerId p = player.get();
            Optional<String> own = playerData.get(p, PLAYER_KEY_PREFIX + definition.id());
            if (own.isPresent()) {
                if (definition.type().parse(own.get()).isSuccess()) {
                    return Optional.of(Map.entry(SettingLayer.PLAYER, own.get()));
                }
                reportInvalid(definition, Optional.of(p), Optional.empty(), own.get());
            }
            // Asked for only now: a player's own value, or a setting with no world value, needs no world.
            String worldName = layers.hasWorldValue(definition.id()) ? world.get() : "";
            if (!worldName.isEmpty()) {
                Optional<String> layer = layers.get(definition.id(), SettingLayer.WORLD, worldName);
                if (layer.isPresent()) {
                    if (definition.type().parse(layer.get()).isSuccess()) {
                        return Optional.of(Map.entry(SettingLayer.WORLD, layer.get()));
                    }
                    reportInvalid(definition, Optional.of(p), Optional.of(worldName), layer.get());
                }
            }
        }
        if (definition.isLayered()) {
            Optional<String> server = layers.get(definition.id(), SettingLayer.SERVER, null);
            if (server.isPresent()) {
                if (definition.type().parse(server.get()).isSuccess()) {
                    return Optional.of(Map.entry(SettingLayer.SERVER, server.get()));
                }
                reportInvalid(definition, Optional.empty(), Optional.of("<server>"), server.get());
            }
        }
        return Optional.empty();
    }

    private void reportInvalid(
            SettingDefinition<?> definition, Optional<PlayerId> player, Optional<String> world, String text) {
        String key = reportKey(definition.id(), player) + "#" + world.orElse("none");
        if (reportedInvalid.add(key)) {
            log.warn("The stored value of " + definition.id()
                    + player.map(p -> " for player " + p).orElse("")
                    + world.map(w -> " for world " + w).orElse("") + " is not a valid "
                    + definition.type().describe() + "; using the next value");
        }
    }

    /** The world the player last entered, or empty text when the player is not in one. */
    private String worldOf(PlayerId player) {
        return worlds.of(player).orElse("");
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
            return typed(definition(), Optional.empty(), Optional.empty());
        }

        @Override
        public T get(PlayerId player) {
            SettingDefinition<T> definition = definition();
            return typed(
                    definition,
                    definition.scope() == SettingScope.PLAYER ? Optional.of(player) : Optional.empty(),
                    Optional.empty());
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
