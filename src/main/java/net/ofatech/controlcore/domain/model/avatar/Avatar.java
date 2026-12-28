package net.ofatech.controlcore.domain.model.avatar;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A picture a viewer's game has been sent.
 *
 * @param texturePath relative to {@code Common/UI/Custom}
 * @param release gives the picture's place back; {@link #close()} runs it
 */
public record Avatar(String texturePath, Runnable release) implements AutoCloseable {

    public Avatar {
        Guard.notBlank(texturePath, "texturePath");
        Guard.notNull(release, "release");
    }

    @Override
    public void close() {
        release.run();
    }
}
