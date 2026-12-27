package net.ofatech.controlcore.application.players;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.result.Error;

public final class PlayerRights {

    public static final String NODE = "players";
    public static final String KICK = "players.kick";
    public static final String GAME_MODE = "players.gamemode";
    public static final String TELEPORT = "players.teleport";
    public static final String WHITELIST = "players.whitelist";
    public static final String MUTE = "players.mute";
    public static final String FREEZE = "players.freeze";
    public static final String INVENTORY = "players.inventory";
    public static final String NOTES = "players.notes";
    public static final String WARN = "players.warn";
    public static final String REPORTS = "players.reports";
    public static final String CHAT_FILTER_EXEMPT = "players.chat.exempt";

    private final SettingPermissionPolicy policy;
    private final Permissions permissions;
    private final BansService bans;

    public PlayerRights(SettingPermissionPolicy policy, Permissions permissions, BansService bans) {
        this.policy = policy;
        this.permissions = permissions;
        this.bans = bans;
    }

    // players.inventory is left out: the inventory view also needs the players node, so it alone gives nothing to do.
    private static final List<String> ACTION_NODES =
            List.of(KICK, GAME_MODE, TELEPORT, WHITELIST, MUTE, FREEZE, WARN, REPORTS);

    public boolean maySee(Optional<PlayerId> who) {
        return may(who, NODE) || bans.mayManage(who) || ACTION_NODES.stream().anyMatch(node -> may(who, node));
    }

    public boolean mayInspect(Optional<PlayerId> who) {
        return may(who, NODE);
    }

    boolean may(Optional<PlayerId> who, String node) {
        return isAdmin(who) || permissions.hasOwn(who.get(), node);
    }

    /** Staff notes: only who holds the notes right, and admins. Like the inventory right, it also needs the players one to be reached on screen. */
    boolean mayNote(Optional<PlayerId> who) {
        return may(who, NOTES);
    }

    boolean mayForget(Optional<PlayerId> who) {
        return isAdmin(who);
    }

    /** Staff reports: see the inbox and close reports. Like the notes right, it also needs the players one to be reached on screen. */
    public boolean mayReport(Optional<PlayerId> who) {
        return may(who, REPORTS);
    }

    boolean mayChangeGroups(Optional<PlayerId> who) {
        return isAdmin(who);
    }

    boolean mayChangeDeathRules(Optional<PlayerId> who) {
        return isAdmin(who);
    }

    boolean mayInspectInventoryOf(Optional<PlayerId> who, PlayerId target) {
        return may(who, INVENTORY) && (isAdmin(who) || !policy.isAdmin(target));
    }

    boolean mayLookInto(Optional<PlayerId> who, PlayerId owner) {
        return mayInspect(who) && mayInspectInventoryOf(who, owner);
    }

    Optional<Error> protects(Optional<PlayerId> who, PlayerId target, String targetName) {
        return !isAdmin(who) && policy.isAdmin(target)
                ? Optional.of(PlayerErrors.protectedAdmin(targetName))
                : Optional.empty();
    }

    boolean isAdmin(PlayerId target) {
        return policy.isAdmin(target);
    }

    static Optional<Error> self(Optional<PlayerId> who, PlayerId target) {
        return who.filter(target::equals).map(same -> PlayerErrors.self());
    }

    PlayersView.Rights rights(Optional<PlayerId> who) {
        return new PlayersView.Rights(
                may(who, KICK),
                may(who, GAME_MODE),
                may(who, TELEPORT),
                bans.mayManage(who),
                may(who, WHITELIST),
                mayChangeGroups(who),
                may(who, MUTE),
                may(who, FREEZE),
                may(who, INVENTORY),
                mayInspect(who),
                mayNote(who),
                mayForget(who),
                may(who, WARN),
                mayReport(who));
    }

    private boolean isAdmin(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }
}
