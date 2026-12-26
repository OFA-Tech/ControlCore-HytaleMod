package net.ofatech.controlcore.application.hub;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.HubUpcomingApi;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.restart.RestartService;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.server.MaintenanceState;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Kept in memory, so drawing Home calls no mod code. A mod posts again after a restart. */
public final class UpcomingService implements HubUpcomingApi {

    private static final int TITLE_LENGTH = 60;
    private static final String RESTART = "controlcore:restart";
    private static final String MAINTENANCE = "controlcore:maintenance-ends";

    private final Map<String, Upcoming> everyone = new LinkedHashMap<>();
    private final Map<PlayerId, Map<String, Upcoming>> forPlayer = new HashMap<>();
    private final RestartService restart;
    private final MaintenanceService maintenance;
    private final Clock clock;
    private final ActingPlayers acting;

    public UpcomingService(RestartService restart, MaintenanceService maintenance, Clock clock, ActingPlayers acting) {
        this.restart = restart;
        this.maintenance = maintenance;
        this.clock = clock;
        this.acting = acting;
    }

    @Override
    public HubUpcomingApi actingFor(PlayerId player) {
        return new ActingUpcoming(this, acting.of(player));
    }

    @Override
    public Result<Void> post(Upcoming entry) {
        return put(everyone, Guard.notNull(entry, "entry"));
    }

    @Override
    public Result<Void> post(PlayerId player, Upcoming entry) {
        Guard.notNull(player, "player");
        Guard.notNull(entry, "entry");
        synchronized (this) {
            return put(forPlayer.computeIfAbsent(player, key -> new LinkedHashMap<>()), entry);
        }
    }

    private synchronized Result<Void> put(Map<String, Upcoming> where, Upcoming entry) {
        Instant now = clock.now();
        if (!entry.at().isAfter(now)) {
            return Result.failure(Error.validation(
                    "Upcoming.Past",
                    Text.key("controlcore.errors.upcoming.past", "{id} is already in the past, so it was not added.")
                            .with("id", entry.id())));
        }
        where.values().removeIf(old -> !old.at().isAfter(now));
        if (!where.containsKey(entry.id())
                && where.values().stream()
                                .filter(old -> old.mod().equals(entry.mod()))
                                .count()
                        >= LIMIT) {
            return Result.failure(Error.conflict(
                    "Upcoming.TooMany",
                    Text.key(
                                    "controlcore.errors.upcoming.too_many",
                                    "{mod} already has {limit} entries here, so {id} was not added.")
                            .with("mod", entry.mod(), "limit", LIMIT, "id", entry.id())));
        }
        where.put(entry.id(), entry);
        return Result.success();
    }

    @Override
    public synchronized void withdraw(String id) {
        everyone.remove(SettingId.of(id).toString());
    }

    @Override
    public synchronized void withdraw(PlayerId player, String id) {
        Map<String, Upcoming> own = forPlayer.get(Guard.notNull(player, "player"));
        if (own != null) {
            own.remove(SettingId.of(id).toString());
        }
    }

    @Override
    public synchronized List<Upcoming> of(PlayerId player) {
        Guard.notNull(player, "player");
        Map<String, Upcoming> seen = new LinkedHashMap<>();
        collect(everyone, seen);
        collect(forPlayer.getOrDefault(player, Map.of()), seen);
        return sorted(seen);
    }

    /** What every player sees; for the console, which has no player. */
    synchronized List<Upcoming> ofEveryone() {
        Map<String, Upcoming> seen = new LinkedHashMap<>();
        collect(everyone, seen);
        return sorted(seen);
    }

    private void collect(Map<String, Upcoming> from, Map<String, Upcoming> into) {
        Instant now = clock.now();
        from.values().removeIf(entry -> !entry.at().isAfter(now));
        into.putAll(from);
    }

    private List<Upcoming> sorted(Map<String, Upcoming> seen) {
        Instant now = clock.now();
        List<Upcoming> all = new ArrayList<>(seen.values());
        restart.remaining()
                .ifPresent(left -> all.add(
                        Upcoming.of(RESTART, Text.key("controlcore.hub.upcoming.restart", "Restart"), now.plus(left))));
        MaintenanceState state = maintenance.state();
        state.until()
                .filter(end -> end.isAfter(now))
                .ifPresent(end -> all.add(Upcoming.of(
                        MAINTENANCE,
                        Text.key("controlcore.hub.upcoming.maintenance_ends", "Maintenance mode ends"),
                        end)));
        all.sort(Comparator.comparing(Upcoming::at).thenComparing(Upcoming::id));
        return List.copyOf(all);
    }

    /** "Full moon in 2 h 0 min", in the viewer's language, with the title cut after 60 characters. */
    String line(Upcoming entry, Translator tr) {
        return title(entry, tr) + " " + tr.translate(in(entry));
    }

    String title(Upcoming entry, Translator tr) {
        String title = tr.translate(entry.title());
        return title.length() <= TITLE_LENGTH ? title : title.substring(0, TITLE_LENGTH - 1) + "\u2026";
    }

    /** How long until a moment, in words, rounded down. */
    Text in(Upcoming entry) {
        Duration left = Duration.between(clock.now(), entry.at());
        if (left.toDays() > 0) {
            return Text.key("controlcore.hub.upcoming.in_days", "in {days} d {hours} h")
                    .with("days", left.toDays(), "hours", left.toHoursPart());
        }
        if (left.toHours() > 0) {
            return Text.key("controlcore.hub.upcoming.in_hours", "in {hours} h {minutes} min")
                    .with("hours", left.toHours(), "minutes", left.toMinutesPart());
        }
        return left.toMinutes() > 0
                ? Text.key("controlcore.hub.upcoming.in_minutes", "in {minutes} min")
                        .with("minutes", left.toMinutes())
                : Text.key("controlcore.hub.upcoming.in_soon", "in less than a minute");
    }
}
