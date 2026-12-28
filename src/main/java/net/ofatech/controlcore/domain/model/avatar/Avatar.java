package net.ofatech.controlcore.domain.model.avatar;

import net.ofatech.controlcore.domain.guard.Guard;

/**
 * A picture a viewer's game has been sent.
 *
 * @param texturePath relative to {@code Common/UI/Custom}
 * @param x the left edge of the part of the texture to show, in the texture's own pixels
 * @param y the top edge of that part
 * @param width the width of that part
 * @param height the height of that part
 * @param release gives the picture's place back; {@link #close()} runs it
 */
public record Avatar(String texturePath, int x, int y, int width, int height, Runnable release)
        implements AutoCloseable {

    public Avatar {
        Guard.notBlank(texturePath, "texturePath");
        Guard.notNull(release, "release");
    }

    @Override
    public void close() {
        release.run();
    }
}
