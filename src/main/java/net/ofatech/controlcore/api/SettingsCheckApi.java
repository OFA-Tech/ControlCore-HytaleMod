package net.ofatech.controlcore.api;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Looks for unknown keys and wrong values in ControlCore's settings files, as they are on disk. Changes nothing.
 *
 * @since API 2.12.0
 */
public interface SettingsCheckApi {

    /** The same calls, refused unless this player is an admin. */
    SettingsCheckApi actingFor(PlayerId player);

    /** Reads the files away from the caller's thread; the future completes on another one. */
    CompletableFuture<Result<List<SettingsIssue>>> check();
}
