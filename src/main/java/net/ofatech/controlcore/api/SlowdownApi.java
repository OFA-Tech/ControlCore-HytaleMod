package net.ofatech.controlcore.api;

import java.time.Duration;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.server.SlowdownStatus;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Slowdown protection: what it has lowered, and putting it back. After every change
 * {@link net.ofatech.controlcore.domain.event.SlowdownChanged} is sent.
 *
 * @since API 2.11.0
 */
public interface SlowdownApi {

    /** The same calls, refused unless this player is an admin. */
    SlowdownApi actingFor(PlayerId player);

    Result<SlowdownStatus> status();

    /** Puts every lowered value back now. It can be lowered again if the lag goes on. */
    Result<Void> restoreNow();

    /**
     * Puts every lowered value back and lowers nothing for this long. A restart ends the pause.
     *
     * @param time more than zero and at most 24 hours
     */
    Result<Void> pause(Duration time);
}
