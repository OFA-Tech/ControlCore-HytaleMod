package net.ofatech.controlcore.domain.model.avatar;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Which picture of a player is wanted. Only a player and fixed choices: never a name or an address. */
public record AvatarRequest(PlayerId player, Shot shot, Angle angle, Size size, Look look) {

    public enum Shot {
        HEAD,
        /** The upper part of the full body. */
        BUST,
        FULL
    }

    public enum Look {
        NORMAL,
        GREY,
        /** One dark shape, for a player not yet discovered. */
        SILHOUETTE
    }

    /** The player's turn in steps of 45 degrees. */
    public enum Angle {
        FRONT,
        A45,
        A90,
        A135,
        BACK,
        A225,
        A270,
        A315;

        public int degrees() {
            return ordinal() * 45;
        }
    }

    public enum Size {
        SMALL(64),
        LARGE(256);

        private final int pixels;

        Size(int pixels) {
            this.pixels = pixels;
        }

        public int pixels() {
            return pixels;
        }
    }

    public AvatarRequest {
        Guard.notNull(player, "player");
        Guard.notNull(shot, "shot");
        Guard.notNull(angle, "angle");
        Guard.notNull(size, "size");
        Guard.notNull(look, "look");
    }

    public static AvatarRequest of(PlayerId player, Shot shot) {
        return new AvatarRequest(player, shot, Angle.FRONT, Size.SMALL, Look.NORMAL);
    }

    public AvatarRequest withAngle(Angle changed) {
        return new AvatarRequest(player, shot, changed, size, look);
    }

    public AvatarRequest withSize(Size changed) {
        return new AvatarRequest(player, shot, angle, changed, look);
    }

    public AvatarRequest withLook(Look changed) {
        return new AvatarRequest(player, shot, angle, size, changed);
    }
}
