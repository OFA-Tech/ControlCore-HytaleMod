package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.PlayerSession;
import net.ofatech.controlcore.api.SessionsApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;

@AutoService(SessionsApi.class)
public final class SessionService implements SessionsApi {

    public static final String FIRST_JOIN = "session.first-join";
    public static final String LAST_SEEN = "session.last-seen";
    static final String PLAYTIME = "session.playtime-seconds";
    static final String PREVIOUS_SEEN = "session.previous-seen";
    public static final String NAME = "session.name";

    private final PlayerData data;
    private final Players players;
    private final Clock clock;
    private final PlayerContext context;
    private final Map<PlayerId, Instant> onlineSince = new ConcurrentHashMap<>();
    private final PlayerWorlds worlds;

    private final ActingPlayers acting;

    public SessionService(
            PlayerData data,
            Players players,
            Clock clock,
            PlayerContext context,
            ActingPlayers acting,
            PlayerWorlds worlds) {
        this.worlds = worlds;
        this.acting = acting;
        this.data = data;
        this.players = players;
        this.clock = clock;
        this.context = context;
    }

    @Override
    public SessionsApi actingFor(PlayerId player) {
        return new ActingSessions(this, acting.of(player));
    }

    public synchronized boolean joined(PlayerInfo player) {
        if (onlineSince.containsKey(player.id())) {
            return false;
        }
        Instant now = clock.now();
        // Before the saves: one that fails must not leave an online player counted as not joined.
        onlineSince.put(player.id(), now);
        boolean first = data.get(player.id(), FIRST_JOIN).isEmpty();
        if (first) {
            data.put(player.id(), FIRST_JOIN, now.toString());
        }
        data.get(player.id(), LAST_SEEN).ifPresent(seen -> data.put(player.id(), PREVIOUS_SEEN, seen));
        data.put(player.id(), LAST_SEEN, now.toString());
        data.put(player.id(), NAME, player.name());
        return first;
    }

    /** Whether the player was online: Hytale can report one leave twice, or a leave without a join. */
    public synchronized boolean left(PlayerInfo player) {
        Instant since = onlineSince.remove(player.id());
        worlds.left(player.id());
        Instant now = clock.now();
        if (since != null) {
            long seconds = storedPlaytime(player.id())
                    + Math.max(0, Duration.between(since, now).toSeconds());
            data.put(player.id(), PLAYTIME, Long.toString(seconds));
        }
        data.put(player.id(), LAST_SEEN, now.toString());
        return since != null;
    }

    public void enteredWorld(PlayerId player, String world) {
        worlds.entered(player, world);
    }

    @Override
    public Optional<PlayerSession> find(PlayerId player) {
        Optional<Instant> first = instant(player, FIRST_JOIN);
        if (first.isEmpty()) {
            return Optional.empty();
        }
        Optional<Instant> since = Optional.ofNullable(onlineSince.get(player));
        Duration playtime = Duration.ofSeconds(storedPlaytime(player))
                .plus(since.map(start -> Duration.between(start, clock.now()))
                        .filter(running -> !running.isNegative())
                        .orElse(Duration.ZERO));
        String name = players.find(player)
                .map(PlayerInfo::name)
                .or(() -> data.get(player, NAME))
                .orElse(player.toString());
        return Optional.of(new PlayerSession(
                player, name, first.get(), instant(player, LAST_SEEN).orElse(first.get()), since, playtime));
    }

    /** As {@link #find(PlayerId)}, with a player the viewer may not see shown as they were while offline. */
    public Optional<PlayerSession> find(Optional<PlayerId> viewer, PlayerId player) {
        Optional<PlayerSession> found = find(player);
        if (!players.concealed(viewer, player)) {
            return found;
        }
        return found.map(session -> new PlayerSession(
                player,
                session.name(),
                session.firstJoin(),
                lastSeen(viewer, player).orElse(session.firstJoin()),
                Optional.empty(),
                Duration.ofSeconds(storedPlaytime(player))));
    }

    /** When the player was last on the server, as the viewer may know it. */
    public Optional<Instant> lastSeen(Optional<PlayerId> viewer, PlayerId player) {
        if (!players.concealed(viewer, player)) {
            return instant(player, LAST_SEEN);
        }
        return instant(player, PREVIOUS_SEEN).or(() -> instant(player, FIRST_JOIN));
    }

    @Override
    public Collection<PlayerSession> online() {
        List<PlayerSession> sessions = new ArrayList<>();
        for (PlayerId player : onlineSince.keySet()) {
            find(player).ifPresent(sessions::add);
        }
        return sessions;
    }

    boolean concealed(PlayerId viewer, PlayerId other) {
        return players.concealed(Optional.of(viewer), other);
    }

    @Override
    public Optional<String> world(PlayerId player) {
        return worlds.of(player);
    }

    @Override
    public boolean inCombat(PlayerId player) {
        return context.current(player).inCombat();
    }

    private long storedPlaytime(PlayerId player) {
        return data.get(player, PLAYTIME)
                .filter(text -> text.matches("\\d{1,15}"))
                .map(Long::parseLong)
                .orElse(0L);
    }

    private Optional<Instant> instant(PlayerId player, String key) {
        try {
            return data.get(player, key).map(Instant::parse);
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
