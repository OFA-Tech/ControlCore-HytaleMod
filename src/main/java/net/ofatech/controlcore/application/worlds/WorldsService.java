package net.ofatech.controlcore.application.worlds;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.PlayerMovementApi.Multiplier;
import net.ofatech.controlcore.api.PlayerMovementApi.Stat;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning.Tuning;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.Worlds;

public final class WorldsService {

    static final Duration SETTLE = Duration.ofMillis(750);
    static final double MOST_RATIO = 5.0;
    private static final Text PERFORMANCE = Text.key("controlcore.settings.category.performance", "Performance");
    private static final Text MOVEMENT = Text.key("controlcore.settings.category.movement", "Movement");

    private final ServerConfigEditor serverConfig;
    private final Worlds worlds;
    private final PlayerTuning tuning;
    private final Players players;
    private final Scheduler scheduler;
    private final Setting<Boolean> pauseEmpty;
    private final Setting<Integer> sectionsPerSecond;
    private final Setting<Integer> sectionsPerTick;
    private final Setting<Integer> speed;
    private final Setting<Integer> jump;
    private final Set<String> pausedByUs = ConcurrentHashMap.newKeySet();
    private final Set<PlayerId> frozen = ConcurrentHashMap.newKeySet();
    private final Set<PlayerId> written = ConcurrentHashMap.newKeySet();
    private final MovementFactors movement;

    public WorldsService(
            SettingsRegistry settings,
            ServerConfigEditor serverConfig,
            Worlds worlds,
            PlayerTuning tuning,
            Players players,
            Scheduler scheduler,
            MovementFactors movement) {
        this.movement = movement;
        this.serverConfig = serverConfig;
        this.worlds = worlds;
        this.tuning = tuning;
        this.players = players;
        this.scheduler = scheduler;
        this.pauseEmpty = settings.register(SettingDefinition.server(
                                "controlcore", "pause-empty-worlds", SettingType.bool(), false)
                        .named(Text.key("controlcore.settings.pause_empty_worlds.name", "Pause empty worlds"))
                        .describedAs(Text.key(
                                "controlcore.settings.pause_empty_worlds.desc",
                                "Worlds nobody is in stop updating (saves CPU) and resume when a player arrives."))
                        .inCategory(PERFORMANCE))
                .value();
        this.sectionsPerSecond = settings.register(SettingDefinition.server(
                                "controlcore", "chunk-sections-per-second", SettingType.integer(0, 2560), 0)
                        .named(Text.key(
                                "controlcore.settings.chunk_sections_per_second.name", "Chunk loading per second"))
                        .describedAs(Text.key(
                                "controlcore.settings.chunk_sections_per_second.desc",
                                "Most chunk sections sent to each player per second; 0 keeps Hytale's own limit."
                                        + " Lower smooths CPU and bandwidth when many players explore."))
                        .inCategory(PERFORMANCE))
                .value();
        this.sectionsPerTick = settings.register(SettingDefinition.server(
                                "controlcore", "chunk-sections-per-tick", SettingType.integer(0, 256), 0)
                        .named(Text.key("controlcore.settings.chunk_sections_per_tick.name", "Chunk loading per tick"))
                        .describedAs(Text.key(
                                "controlcore.settings.chunk_sections_per_tick.desc",
                                "Most chunk sections sent to each player per tick; 0 keeps Hytale's own limit."))
                        .inCategory(PERFORMANCE))
                .value();
        this.speed = settings.register(SettingDefinition.server(
                                "controlcore", "player-speed", SettingType.integer(10, 500), 100)
                        .named(Text.key("controlcore.settings.player_speed.name", "Player speed (%)"))
                        .describedAs(Text.key(
                                "controlcore.settings.player_speed.desc",
                                "Movement speed of every player; a world can override it in Server Configs → Worlds."))
                        .inCategory(MOVEMENT))
                .value();
        this.jump = settings.register(SettingDefinition.server(
                                "controlcore", "player-jump", SettingType.integer(10, 500), 100)
                        .named(Text.key("controlcore.settings.player_jump.name", "Jump strength (%)"))
                        .describedAs(Text.key(
                                "controlcore.settings.player_jump.desc",
                                "Jump strength of every player; a world can override it in Server Configs → Worlds."))
                        .inCategory(MOVEMENT))
                .value();
    }

    public void start() {
        worlds.applySaved();
        sectionsPerSecond.onChange(change -> tuneEveryone());
        sectionsPerTick.onChange(change -> tuneEveryone());
        speed.onChange(change -> tuneEveryone());
        jump.onChange(change -> tuneEveryone());
        pauseEmpty.onChange(change -> checkEmptyWorlds());
        serverConfig.onAnyChange(change -> {
            String key = change.id().key();
            if (ServerConfigEditor.isWorld(change.id())
                    && (key.endsWith("." + suffix(Worlds.SPEED)) || key.endsWith("." + suffix(Worlds.JUMP)))) {
                tuneEveryone();
            }
        });
        tuneEveryone();
    }

    public void stop() {
        pausedByUs.forEach(world -> worlds.setPaused(world, false));
        pausedByUs.clear();
    }

    public void tick() {
        worlds.applySaved();
        checkEmptyWorlds();
        healManaged();
    }

    public void tuneLater(PlayerInfo player) {
        scheduler.runLater(SETTLE, () -> tune(player.id()));
    }

    public void entered(PlayerInfo player, String world) {
        if (pausedByUs.remove(world)) {
            worlds.setPaused(world, false);
        }
        tuneLater(player);
    }

    public boolean setFrozen(PlayerId player, boolean freeze) {
        boolean changed = freeze ? frozen.add(player) : frozen.remove(player);
        if (changed) {
            tune(player);
        }
        return changed;
    }

    /** The admin's percent for one stat: the world's override if the player's world has one, else the server value. */
    public int adminPercent(PlayerId player, Stat stat) {
        Optional<String> world = tuning.worldOf(player);
        return stat == Stat.SPEED
                ? world.flatMap(name -> override(name, Worlds.SPEED)).orElse(speed.get())
                : world.flatMap(name -> override(name, Worlds.JUMP)).orElse(jump.get());
    }

    public boolean frozen(PlayerId player) {
        return frozen.contains(player);
    }

    /** The ratio to the game's default: the admin's percent times every factor, at most 5.0; 0 when frozen. */
    public double ratio(PlayerId player, Stat stat) {
        if (frozen.contains(player)) {
            return 0;
        }
        double ratio = adminPercent(player, stat) / 100.0;
        for (Multiplier factor : movement.list(player, stat)) {
            ratio *= factor.factor();
        }
        return Math.min(ratio, MOST_RATIO);
    }

    /**
     * One line per stat for an admin to read: the admin's percent, the factors and what results, or the freeze. Empty
     * when the player is not online.
     */
    public Optional<List<String>> movementLines(PlayerId player, Translator tr) {
        if (players.find(player).isEmpty()) {
            return Optional.empty();
        }
        List<String> lines = new ArrayList<>();
        for (Stat stat : Stat.values()) {
            String name = tr.t("controlcore.players.movement." + stat.name().toLowerCase(Locale.ROOT));
            if (frozen.contains(player)) {
                lines.add(tr.t("controlcore.players.movement.frozen", "stat", name));
                continue;
            }
            StringBuilder factors = new StringBuilder();
            for (Multiplier factor : movement.list(player, stat)) {
                factors.append(' ')
                        .append(tr.t(
                                "controlcore.players.movement.factor",
                                "factor",
                                number(factor.factor()),
                                "mod",
                                factor.modId(),
                                "name",
                                factor.name()));
            }
            lines.add(tr.t(
                    "controlcore.players.movement.line",
                    "stat",
                    name,
                    "admin",
                    adminPercent(player, stat),
                    "factors",
                    factors.toString(),
                    "result",
                    number(ratio(player, stat) * 100)));
        }
        return Optional.of(lines);
    }

    private static String number(double value) {
        return new DecimalFormat("0.##", DecimalFormatSymbols.getInstance(Locale.ROOT)).format(value);
    }

    /** What to write: movement only if an admin changed it, the player is frozen, a mod added a factor or we wrote before. */
    public Tuning tuningFor(PlayerId player) {
        boolean managed = frozen.contains(player)
                || movement.any(player)
                || adminPercent(player, Stat.SPEED) != 100
                || adminPercent(player, Stat.JUMP) != 100;
        if (!managed) {
            return new Tuning(1.0, 1.0, sectionsPerSecond.get(), sectionsPerTick.get(), false);
        }
        return new Tuning(
                ratio(player, Stat.SPEED),
                ratio(player, Stat.JUMP),
                sectionsPerSecond.get(),
                sectionsPerTick.get(),
                true);
    }

    /** Writes the player's movement now: only if it is managed, or once to put it back when the last reason ended. */
    public void tune(PlayerId player) {
        Tuning wanted = tuningFor(player);
        if (wanted.movement()) {
            written.add(player);
        } else if (written.remove(player)) {
            wanted = new Tuning(1.0, 1.0, wanted.sectionsPerSecond(), wanted.sectionsPerTick(), true);
        }
        tuning.apply(player, wanted);
    }

    /** A player left: their factors and what we wrote go with them. */
    public void left(PlayerId player) {
        movement.forget(player);
        written.remove(player);
    }

    private void healManaged() {
        // A player who lost their last factor is in written, so the loop below puts them back in this same tick.
        movement.dropMissingMods();
        Set<PlayerId> again = new java.util.HashSet<>(written);
        again.addAll(movement.players());
        again.stream().filter(id -> players.find(id).isPresent()).forEach(this::tune);
    }

    private void tuneEveryone() {
        players.online().forEach(player -> tune(player.id()));
    }

    private void checkEmptyWorlds() {
        boolean enabled = pauseEmpty.get();
        for (String world : worlds.names()) {
            boolean empty = worlds.players(world) == 0;
            if (enabled && empty && !worlds.isPaused(world)) {
                worlds.setPaused(world, true);
                pausedByUs.add(world);
            } else if ((!enabled || !empty) && pausedByUs.remove(world)) {
                worlds.setPaused(world, false);
            }
        }
    }

    private Optional<Integer> override(String world, String path) {
        var read = serverConfig.read(ServerConfigEditor.worldIdOf(world, path), Optional.empty());
        return (read.isSuccess() ? Optional.of(read.value()) : Optional.<SettingSnapshot>empty())
                .map(SettingSnapshot::value)
                .flatMap(WorldsService::number)
                .filter(percent -> percent > 0);
    }

    private static Optional<Integer> number(String text) {
        try {
            return Optional.of(Integer.parseInt(text.strip()));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    private static String suffix(String path) {
        return ServerConfigEditor.idOf(path).key();
    }
}
