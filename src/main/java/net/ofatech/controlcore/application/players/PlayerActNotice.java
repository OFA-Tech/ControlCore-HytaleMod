package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.system.Clock;

/** Tells a stopped player why, at most once every few seconds, because a held key or a repeated command asks again. */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class PlayerActNotice implements ModEventHandler<PlayerLeft> {

    private static final Duration QUIET = Duration.ofSeconds(3);

    private final Texts texts;
    private final Messenger messenger;
    private final Clock clock;
    private final Map<PlayerId, Instant> told = new ConcurrentHashMap<>();

    public PlayerActNotice(Texts texts, Messenger messenger, Clock clock) {
        this.texts = texts;
        this.messenger = messenger;
        this.clock = clock;
    }

    /** The first reason a guard gave, and the commands the guards leave open. */
    public void tell(PlayerId player, List<PlayerActService.Stop> stops) {
        Instant now = clock.now();
        Instant last = told.get(player);
        if (last != null && now.isBefore(last.plus(QUIET))) {
            return;
        }
        told.put(player, now);
        messenger.send(player, text(player, stops));
    }

    /** "You can't do that right now.", the first reason a guard gave, and the commands the guards leave open. */
    String text(PlayerId player, List<PlayerActService.Stop> stops) {
        Translator tr = texts.forPlayer(Optional.of(player));
        StringBuilder text = new StringBuilder(tr.t("controlcore.player_acts.stopped"));
        stops.stream()
                .flatMap(stop -> stop.reason().stream())
                .findFirst()
                .ifPresent(reason -> text.append(' ').append(reason));
        String wayOut = stops.stream()
                .flatMap(stop -> stop.wayOut().stream())
                .distinct()
                .map(command -> "/" + command)
                .collect(Collectors.joining(", "));
        if (!wayOut.isEmpty()) {
            text.append(' ').append(tr.t("controlcore.player_acts.way_out", "commands", wayOut));
        }
        return text.toString();
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        told.remove(event.player().id());
    }
}
