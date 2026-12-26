package net.ofatech.controlcore.application.hub;

import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.HubTrackingApi;
import net.ofatech.controlcore.application.hud.HudService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hud.HudElement;
import net.ofatech.controlcore.domain.model.hud.TrackedBox;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.OverlayDisplay;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;

/** Kept in memory. Only {@link #draw} sends to the screen, so a player's box changes at most once for each call. */
public final class TrackingService implements HubTrackingApi {

    private static final SettingId ELEMENT = new SettingId("controlcore", "tracked");

    private final Map<PlayerId, Tracked> tracked = new ConcurrentHashMap<>();
    // The box the Track button of "Coming up" made, by the very object kept in `tracked`. Any track or update by a mod
    // puts another object there, so the box is the mod's from then on and is never followed.
    private final Map<PlayerId, Tracked> fromEntry = new ConcurrentHashMap<>();
    // Connections that have a box on screen; touched only by draw().
    private final Map<Object, PlayerId> showing = new WeakHashMap<>();
    private final UpcomingService upcoming;
    private final HudService huds;
    private final OverlayDisplay display;
    private final Players players;
    private final Texts texts;
    private final Clock clock;

    private final ActingPlayers acting;

    public TrackingService(
            UpcomingService upcoming,
            HudService huds,
            OverlayDisplay display,
            Players players,
            Texts texts,
            Clock clock,
            ActingPlayers acting) {
        this.acting = acting;
        this.upcoming = upcoming;
        this.huds = huds;
        this.display = display;
        this.players = players;
        this.texts = texts;
        this.clock = clock;
        huds.register(HudElement.of(ELEMENT.namespace(), ELEMENT.key())
                .displayName(Text.key("controlcore.hud.tracked.name", "Tracked goal"))
                .describedAs(Text.key(
                        "controlcore.hud.tracked.desc",
                        "The box with the one goal you chose to keep on your screen.")));
    }

    @Override
    public HubTrackingApi actingFor(PlayerId player) {
        return new ActingTracking(this, acting.of(player));
    }

    @Override
    public void track(PlayerId player, Tracked what) {
        tracked.put(Guard.notNull(player, "player"), Guard.notNull(what, "tracked"));
    }

    @Override
    public void update(PlayerId player, String id, Tracked what) {
        Guard.notNull(what, "tracked");
        if (!what.id().equals(folded(id))) {
            throw new DomainException("The id of the new box must be " + id + ", not " + what.id());
        }
        tracked.computeIfPresent(
                Guard.notNull(player, "player"), (key, old) -> old.id().equals(what.id()) ? what : old);
    }

    @Override
    public void end(PlayerId player, String id) {
        String ended = folded(id);
        tracked.computeIfPresent(
                Guard.notNull(player, "player"), (key, old) -> old.id().equals(ended) ? null : old);
    }

    @Override
    public Optional<String> of(PlayerId player) {
        return Optional.ofNullable(tracked.get(Guard.notNull(player, "player"))).map(Tracked::id);
    }

    Optional<Tracked> current(PlayerId player) {
        return Optional.ofNullable(tracked.get(player));
    }

    boolean stop(PlayerId player) {
        return tracked.remove(player) != null;
    }

    /** The Track button of "Coming up": a box that follows the entry until it ends, as {@link #follow} says. */
    void trackEntry(PlayerId player, Upcoming entry) {
        Tracked made = boxFor(entry);
        tracked.put(Guard.notNull(player, "player"), made);
        fromEntry.put(player, made);
    }

    private static Tracked boxFor(Upcoming entry) {
        return Tracked.of(entry.id(), entry.title(), Text.key("controlcore.hub.upcoming.track_line", "Coming up"))
                .until(entry.at());
    }

    /**
     * Makes each box the Track button made agree with what its player sees in "Coming up" now: it ends when the entry is
     * gone or its time has passed, and takes a new time or title. Reads only what is in memory, so no mod code runs.
     */
    private void follow() {
        fromEntry.forEach((player, made) -> {
            Optional<Upcoming> entry = upcoming.of(player).stream()
                    .filter(each -> each.id().equals(made.id()))
                    .findFirst();
            Tracked[] now = new Tracked[1];
            tracked.computeIfPresent(player, (key, kept) -> {
                if (kept != made) {
                    return kept;
                }
                now[0] = entry.map(found -> {
                            Tracked fresh = boxFor(found);
                            return fresh.equals(made) ? made : fresh;
                        })
                        .orElse(null);
                return now[0];
            });
            fromEntry.computeIfPresent(player, (key, marked) -> marked == made ? now[0] : marked);
        });
    }

    void draw() {
        follow();
        players.online()
                .forEach(player -> players.connection(player.id()).ifPresent(connection -> {
                    PlayerId id = player.id();
                    Tracked what = tracked.get(id);
                    if (what != null && huds.isHere(id) && huds.isVisible(id, ELEMENT)) {
                        // Sent every second, so that the countdown moves.
                        display.tracked(id, Optional.of(box(id, what)));
                        showing.put(connection, id);
                    } else if (showing.remove(connection) != null) {
                        display.tracked(id, Optional.empty());
                    }
                }));
    }

    private TrackedBox box(PlayerId player, Tracked what) {
        Translator tr = texts.forPlayer(Optional.of(player));
        return new TrackedBox(
                cut(tr.translate(what.title()), 60),
                cut(tr.translate(what.line()), 100),
                what.progress().map(p -> p.done() + " / " + p.total()).orElse(""),
                what.progress().map(p -> (double) p.done() / p.total()).orElse(0.0),
                what.until().map(this::countdown).orElse(""));
    }

    private String countdown(java.time.Instant end) {
        Duration left = Duration.between(clock.now(), end);
        long seconds = Math.max(0, left.plusMillis(999).toSeconds());
        return seconds >= 3600
                ? String.format(Locale.ROOT, "%d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
                : String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private static String cut(String text, int length) {
        return text.length() <= length ? text : text.substring(0, length - 1) + "\u2026";
    }

    private static String folded(String id) {
        return SettingId.of(id).toString();
    }
}
