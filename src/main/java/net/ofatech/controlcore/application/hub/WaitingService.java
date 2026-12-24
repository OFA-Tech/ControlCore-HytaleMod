package net.ofatech.controlcore.application.hub;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.HubWaitingApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.event.WaitingAnswered;
import net.ofatech.controlcore.domain.event.WaitingPosted;
import net.ofatech.controlcore.domain.event.WaitingRanOut;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.WaitingText;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.ports.system.Clock;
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

    public WaitingService(
            SavesService saves, WaitingText text, ModCatalog mods, Clock clock, EventPublisher publisher) {
        this.saves = saves;
        this.text = text;
        this.mods = mods;
        this.clock = clock;
        this.publisher = publisher;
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

    @Override
    public Result<Void> answer(PlayerId player, String itemId, String answer) {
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
        Optional<String> json = save(player).read();
        return json.map(text::read).orElse(List.of());
    }

    private Result<Void> write(PlayerId player, List<WaitingItem> items) {
        return save(player).write(text.write(items));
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
