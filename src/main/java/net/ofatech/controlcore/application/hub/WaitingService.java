package net.ofatech.controlcore.application.hub;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.event.WaitingAnswered;
import net.ofatech.controlcore.domain.event.WaitingPosted;
import net.ofatech.controlcore.domain.event.WaitingRanOut;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.WaitingText;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Events are sent outside the lock, because a listener may post the next item. */
public final class WaitingService implements HubWaitingApi {

    private static final SaveFormat FORMAT = SaveFormat.version(1);

    private final SavesService saves;
    private final WaitingText text;
    private final ModCatalog mods;
    private final Clock clock;
    private final EventPublisher publisher;
    private final Log log;
    private final Set<String> told = new HashSet<>();

    private final ActingPlayers acting;

    public WaitingService(
            SavesService saves,
            WaitingText text,
            ModCatalog mods,
            Clock clock,
            EventPublisher publisher,
            Log log,
            ActingPlayers acting) {
        this.acting = acting;
        this.log = log;
        this.saves = saves;
        this.text = text;
        this.mods = mods;
        this.clock = clock;
        this.publisher = publisher;
    }

    @Override
    public HubWaitingApi actingFor(PlayerId player) {
        return new ActingWaiting(this, acting.of(player));
    }

    @Override
    public Result<Void> post(PlayerId player, WaitingItem item) {
        Guard.notNull(item, "item");
        of(player);
        Result<Void> saved;
        synchronized (this) {
            List<WaitingItem> items = new ArrayList<>(read(player));
            int place = place(items, item.id());
            if (place < 0) {
                items.add(item);
            } else {
                items.set(place, item);
            }
            saved = write(player, items);
        }
        return saved.onSuccess(nothing -> publisher.publish(new WaitingPosted(player, item.id())));
    }

    @Override
    public Result<Void> update(PlayerId player, WaitingItem item) {
        Guard.notNull(item, "item");
        of(player);
        synchronized (this) {
            List<WaitingItem> items = new ArrayList<>(read(player));
            int place = place(items, item.id());
            if (place < 0) {
                return unknownItem(item.id());
            }
            items.set(place, item);
            return write(player, items);
        }
    }

    @Override
    public synchronized void withdraw(PlayerId player, String itemId) {
        List<WaitingItem> items = new ArrayList<>(read(player));
        int place = place(items, itemId);
        if (place >= 0) {
            items.remove(place);
            write(player, items);
        }
    }

    @Override
    public List<WaitingItem> of(PlayerId player) {
        Guard.notNull(player, "player");
        List<WaitingItem> left = new ArrayList<>();
        List<WaitingItem> ranOut = new ArrayList<>();
        synchronized (this) {
            Instant now = clock.now();
            for (WaitingItem item : read(player)) {
                boolean over = item.until().filter(end -> !now.isBefore(end)).isPresent();
                (over ? ranOut : left).add(item);
            }
            if (!ranOut.isEmpty()) {
                write(player, left);
            }
        }
        ranOut.forEach(item -> publisher.publish(new WaitingRanOut(player, item.id())));
        return List.copyOf(left);
    }

    /** For a bar of the time left, which needs a start before the end; empty without both. */
    Optional<HubElement.Progress> timeBar(String id, WaitingItem item) {
        return item.since()
                .flatMap(since -> item.until().filter(since::isBefore).map(end -> {
                    double whole = Duration.between(since, end).toMillis();
                    double left = Duration.between(clock.now(), end).toMillis();
                    return HubElement.Progress.of(id, Text.of(""), Math.clamp(left, 0, whole), whole);
                }));
    }

    /** In words, rounded down; empty for an item that never runs out. */
    Optional<Text> timeLeft(WaitingItem item) {
        return item.until().map(end -> {
            Duration left = Duration.between(clock.now(), end);
            if (left.toDays() > 0) {
                return Text.key("controlcore.hub.waiting.left_days", "{days} d {hours} h left")
                        .with("days", left.toDays(), "hours", left.toHoursPart());
            }
            if (left.toHours() > 0) {
                return Text.key("controlcore.hub.waiting.left_hours", "{hours} h {minutes} min left")
                        .with("hours", left.toHours(), "minutes", left.toMinutesPart());
            }
            return left.toMinutes() > 0
                    ? Text.key("controlcore.hub.waiting.left_minutes", "{minutes} min left")
                            .with("minutes", left.toMinutes())
                    : Text.key("controlcore.hub.waiting.left_soon", "Less than a minute left");
        });
    }

    static Text sentBy(PlayerInfo player) {
        return Text.key("controlcore.hub.waiting.from", "{player} sent you this")
                .with("player", player.name());
    }

    @Override
    public Result<Void> answer(PlayerId player, String itemId, String answer) {
        return answer(player, itemId, answer, Optional.empty());
    }

    /** Answers the item as it was drawn, and not another one that took its id since. */
    Result<Void> answer(PlayerId player, WaitingItem drawn, String answer) {
        return answer(player, drawn.id(), answer, Optional.of(drawn));
    }

    private Result<Void> answer(PlayerId player, String itemId, String answer, Optional<WaitingItem> drawn) {
        of(player);
        WaitingItem item;
        Result<Void> saved;
        synchronized (this) {
            List<WaitingItem> items = new ArrayList<>(read(player));
            int place = place(items, itemId);
            if (place < 0) {
                return unknownItem(itemId);
            }
            item = items.get(place);
            if (drawn.isPresent() && !drawn.get().equals(item)) {
                return HomePage.gone();
            }
            if (!item.answers().containsKey(answer)) {
                return Result.failure(Error.validation(
                        "Hub.UnknownAnswer",
                        Text.key("controlcore.errors.hub.unknown_answer", "{answer} is not one of the answers.")
                                .with("answer", answer)));
            }
            if (mods.running(item.modId()).isEmpty()) {
                return Result.failure(Error.unavailable(
                        "Hub.ModMissing",
                        Text.key(
                                        "controlcore.errors.hub.mod_missing",
                                        "{mod} is not running, so your answer was not sent. It keeps waiting for you.")
                                .with("mod", item.modId().substring(item.modId().indexOf(':') + 1))));
            }
            items.remove(place);
            saved = write(player, items);
        }
        return saved.onSuccess(nothing -> publisher.publish(new WaitingAnswered(player, item.id(), answer)));
    }

    private Save save(PlayerId player) {
        return saves.player(player, "controlcore", "waiting", FORMAT);
    }

    private List<WaitingItem> read(PlayerId player) {
        return found(player).items();
    }

    private WaitingText.Found found(PlayerId player) {
        WaitingText.Found found =
                save(player).read().map(text::read).orElseGet(() -> new WaitingText.Found(List.of(), List.of()));
        for (String damaged : found.damaged()) {
            if (told.add(player + damaged)) {
                log.warn("Could not read a waiting item of " + player + ". It is kept in the save but not shown.");
            }
        }
        return found;
    }

    private Result<Void> write(PlayerId player, List<WaitingItem> items) {
        return save(player).write(text.write(items, found(player).damaged()));
    }

    private static int place(List<WaitingItem> items, String itemId) {
        for (int place = 0; place < items.size(); place++) {
            if (items.get(place).id().equalsIgnoreCase(itemId.strip())) {
                return place;
            }
        }
        return -1;
    }

    private static <T> Result<T> unknownItem(String itemId) {
        return Result.failure(Error.notFound(
                "Hub.UnknownItem",
                Text.key("controlcore.errors.hub.unknown_item", "Nothing with the id {item} is waiting any more.")
                        .with("item", itemId)));
    }
}
