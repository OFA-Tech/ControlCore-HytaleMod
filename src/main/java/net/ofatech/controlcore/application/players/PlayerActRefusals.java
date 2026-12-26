package net.ofatech.controlcore.application.players;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;

/** The refusal for a stopped player's travel or private message, for the command and the screen alike. */
public final class PlayerActRefusals {

    private final PlayerActService acts;
    private final PlayerActNotice notice;

    public PlayerActRefusals(PlayerActService acts, PlayerActNotice notice) {
        this.acts = acts;
        this.notice = notice;
    }

    /** Why this player may not do this now, in their language; empty when no guard stops them. */
    public Optional<Error> refusal(PlayerId player, PlayerAct act) {
        List<PlayerActService.Stop> stops = acts.allStopping(player, act);
        if (stops.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(Error.forbidden("PlayerActs.Stopped", Text.of(notice.text(player, stops))));
    }

    /**
     * For a move that is asked again right before it happens: true while no guard stops this player. When one does,
     * its refusal is left in {@code why}, for the caller to give to this same player.
     */
    public boolean stillMay(PlayerId player, PlayerAct act, AtomicReference<Error> why) {
        Optional<Error> stopped = refusal(player, act);
        stopped.ifPresent(why::set);
        return stopped.isEmpty();
    }

    /**
     * Tells this player why, in their language and no more than every few seconds, when a guard stops them from this
     * act. For the player's own sake only: nobody else may be given the reason.
     */
    public boolean tellIfStopped(PlayerId player, PlayerAct act) {
        List<PlayerActService.Stop> stops = acts.allStopping(player, act);
        if (stops.isEmpty()) {
            return false;
        }
        notice.tell(player, stops);
        return true;
    }
}
