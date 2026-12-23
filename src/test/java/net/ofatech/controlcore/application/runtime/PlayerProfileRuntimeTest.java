package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.players.PlayersView.Fact;
import net.ofatech.controlcore.domain.model.players.PlayersView.Profile;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Item;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Section;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlayerProfileRuntimeTest extends RuntimeTestBase {

    private final PlayerId ghost = PlayerId.of(UUID.randomUUID());
    private PlayerInfo admin;
    private PlayerInfo builder;
    private PlayerInfo moderator;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        builder = platform.players.join("Builder");
        moderator = platform.players.join("Moderator");
        platform.deniedNodesFor.put(moderator.id(), List.of("settings", "admin"));
        platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));
        platform.connectedPublisher.publish(new PlayerEnteredWorld(builder, "default"));
        platform.bans.known.put("ghost", ghost);
        platform.bans.known.put("builder", builder.id());
    }

    private PlayersView viewFor(PlayerInfo viewer) {
        platform.commands.run(COMMAND, viewer, Map.of());
        return platform.controlPanel.lastContent.players().orElseThrow();
    }

    private Profile profile(PlayerInfo viewer, PlayerId of) {
        return viewFor(viewer).profile(of.value().toString()).join().value();
    }

    @Test
    void anOnlinePlayerHasFactsAndSlotsThatKeepTheirPlace() {
        Item sword = new Item("hotbar", 3, "Weapon_Sword_Iron", 1);
        platform.admin.inventories.put(builder.id(), List.of(sword));

        Profile profile = profile(admin, builder.id());

        assertThat(profile.entry().name()).isEqualTo("Builder");
        assertThat(profile.entry().online()).isTrue();
        assertThat(profile.facts()).contains(new Fact("World", "default"), new Fact("Ping", "42 ms"));
        assertThat(profile.maySeeInventory()).isTrue();
        assertThat(profile.sections().orElseThrow()).containsExactly(new Section("hotbar", 9, List.of(sword)));
    }

    @Test
    void anOfflinePlayerHasNoSections() {
        Profile profile = profile(admin, ghost);

        assertThat(profile.entry().online()).isFalse();
        assertThat(profile.maySeeInventory()).isTrue();
        assertThat(profile.sections()).isEmpty();
    }

    @Test
    void withoutTheRightTheInventoryIsNotEvenRead() {
        platform.admin.inventories.put(admin.id(), List.of(new Item("hotbar", 0, "Admin_Secret_Blade", 1)));

        Profile adminsOwn = profile(moderator, admin.id());

        assertThat(adminsOwn.maySeeInventory()).isFalse();
        assertThat(adminsOwn.sections()).isEmpty();
        assertThat(platform.admin.inventoryReads).isEmpty();
    }

    @Test
    void theOutcomeSaysWhichRuleDecidesAndOnlyAdminsMayChangeIt() {
        assertThat(profile(admin, builder.id()).outcome()).contains("the game's own rule");

        platform.commands.run("cc-set", admin, Map.of("id", "server:death-rule", "value", "drop"));
        assertThat(profile(admin, builder.id()).outcome()).contains("Drop everything", "server");
        assertThat(profile(admin, ghost).outcome()).contains("Drop everything", "server");

        platform.commands.run("cc-set", admin, Map.of("id", "world:default.death-rule", "value", "keep"));
        assertThat(profile(admin, builder.id()).outcome()).contains("Keep items", "default");

        viewFor(admin).setDeathRule("Builder", DeathRule.custom(30, 5)).join();
        Profile seenByModerator = profile(moderator, builder.id());
        assertThat(seenByModerator.outcome()).contains("30%", "5%", "own rule");
        assertThat(seenByModerator.rule()).isEqualTo(DeathRule.custom(30, 5));
        assertThat(seenByModerator.mayChangeRule()).isFalse();
        assertThat(profile(admin, builder.id()).mayChangeRule()).isTrue();
    }

    @Test
    void banMuteAndFreezeAreNotesAndOnlyTheirOwnChatIsListed() {
        platform.chat.say(builder.id(), "Builder", "hello there");
        platform.chat.say(admin.id(), "Admin", "not theirs");
        PlayersView view = viewFor(admin);
        view.mute("Builder", "1h", true).join();
        view.freeze("Builder", true).join();
        platform.commands.run("cc-ban", admin, Map.of("player", "Builder", "length", "1d", "reason", "grief"));

        Profile profile = profile(admin, builder.id());

        assertThat(profile.notes()).hasSize(3).anyMatch(note -> note.contains("grief"));
        assertThat(profile.chat()).extracting(PlayersView.ChatLine::text).containsExactly("hello there");
    }

    @Test
    void aBansOnlyViewerIsRefused() {
        platform.deniedNodesFor.put(moderator.id(), List.of("settings", "admin", "players", "players.inventory"));

        var refused =
                viewFor(moderator).profile(builder.id().value().toString()).join();

        assertThat(refused.error().code()).isEqualTo("Players.Forbidden");
    }
}
