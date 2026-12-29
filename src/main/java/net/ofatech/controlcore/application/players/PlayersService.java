package net.ofatech.controlcore.application.players;

import java.util.Optional;
import net.ofatech.controlcore.application.avatar.AvatarService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.game.DeathGate;

public final class PlayersService {

    private final PlayersChanges changes;
    private final PlayerRights guard;
    private final PlayerListing listing;
    private final PlayerModeration moderation;
    private final PlayerAccess access;
    private final PlayerControl control;
    private final PlayerDeathRules deathRules;
    private final BansService bans;
    private final ModerationService notes;
    private final Texts texts;
    private final ChatFilter chatFilter;

    public PlayersService(
            PlayersChanges changes,
            PlayerRights guard,
            PlayerListing listing,
            PlayerModeration moderation,
            PlayerAccess access,
            PlayerControl control,
            PlayerDeathRules deathRules,
            BansService bans,
            ModerationService notes,
            Texts texts,
            ChatGate chatGate,
            DeathGate deathGate,
            ChatFilter chatFilter,
            AvatarService avatars) {
        this.avatars = avatars;
        this.notes = notes;
        this.changes = changes;
        this.guard = guard;
        this.listing = listing;
        this.moderation = moderation;
        this.access = access;
        this.control = control;
        this.deathRules = deathRules;
        this.bans = bans;
        this.texts = texts;
        this.chatFilter = chatFilter;
        moderation.listenTo(chatGate);
        chatFilter.listenTo(chatGate);
        deathGate.listen(deathRules::outcome);
    }

    private final AvatarService avatars;

    public boolean maySee(Optional<PlayerId> who) {
        return guard.maySee(who);
    }

    public void joined(PlayerId player) {
        moderation.joined(player);
        changes.fire();
    }

    public void left(PlayerId player) {
        moderation.left(player);
        chatFilter.left(player);
        control.closeInventories(player);
        changes.fire();
    }

    void enteredWorld(PlayerId player) {
        control.closeInventories(player);
    }

    void readInventory(Optional<PlayerId> viewer, PlayerId owner, ChangeContext.Attribution attribution) {
        if (listing.online(viewer, owner)) {
            control.recordLook(viewer, owner, attribution);
        }
    }

    public PlayersView viewedBy(PlayerId viewer) {
        return viewedBy(Optional.of(viewer));
    }

    public PlayersView viewedBy(Optional<PlayerId> viewer) {
        return new PlayersViewer(
                viewer,
                texts.forPlayer(viewer),
                guard,
                listing,
                moderation,
                access,
                control,
                deathRules,
                bans,
                notes.forViewer(viewer),
                changes,
                avatars);
    }
}
