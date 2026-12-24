package net.ofatech.controlcore.domain.model.server;

import java.util.List;

/**
 * What slowdown protection has lowered, so it can be put back after a crash.
 *
 * @param viewOld the view distance to restore, or 0 when it is not lowered
 * @param viewSet what it was last set to
 * @param viewBefore what it was before that, in case the server stopped before the change was made
 * @param spawningOff worlds whose spawning it turned off
 */
public record SlowdownState(int viewOld, int viewSet, int viewBefore, List<String> spawningOff) {

    public static final SlowdownState NONE = new SlowdownState(0, 0, 0, List.of());

    public SlowdownState {
        spawningOff = spawningOff == null ? List.of() : List.copyOf(spawningOff);
    }
}
