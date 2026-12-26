package net.ofatech.controlcore.application.players;

import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Source;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Makes the player behind an {@code actingFor} handle. Rights are asked at every call, not when the handle is made. */
public final class ActingPlayers {

    public static final String ADMINS = "Only admins may do that.";
    public static final String OWN = "A player may only do that for themself.";
    public static final String OWN_OR_ADMIN =
            "A player may only do that for themself; for another player it takes an admin.";

    private final SettingPermissionPolicy policy;
    private final PlayerRights guard;
    private final PlayerDirectory directory;

    public ActingPlayers(SettingPermissionPolicy policy, PlayerRights guard, PlayerDirectory directory) {
        this.policy = policy;
        this.guard = guard;
        this.directory = directory;
    }

    public Acting of(PlayerId player) {
        return new Acting(Guard.notNull(player, "player"));
    }

    public static <T> Result<T> forbidden(String area, String why) {
        return Result.failure(Error.forbidden(area + ".Forbidden", why));
    }

    /** One acting player. */
    public final class Acting {

        private final PlayerId who;

        private Acting(PlayerId who) {
            this.who = who;
        }

        public PlayerId who() {
            return who;
        }

        public boolean admin() {
            return policy.isAdmin(who);
        }

        public boolean own(PlayerId player) {
            return who.equals(player);
        }

        public boolean ownOrAdmin(PlayerId player) {
            return own(player) || admin();
        }

        /** Whether this player has a right that shows the Players list. */
        public boolean seesPlayers() {
            return guard.maySee(Optional.of(who));
        }

        /** Runs a change so that History names this player, the way every acting handle does. */
        public <T> T run(Supplier<T> work) {
            return ChangeContext.as(
                    new ChangeContext.Attribution(Actor.player(who, directory.nameOf(who)), Source.API, 0), work);
        }

        public void act(Runnable work) {
            run(() -> {
                work.run();
                return null;
            });
        }
    }
}
