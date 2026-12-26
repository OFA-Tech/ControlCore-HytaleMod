package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.players.PlayersView.Rights;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Somebody who holds one players.* node and no other may open the panel, reach that action and no other. */
class PlayersSubNodeRuntimeTest extends RuntimeTestBase {

    private static final Map<String, Predicate<Rights>> ACTIONS = new LinkedHashMap<>();

    static {
        ACTIONS.put("players.kick", Rights::kick);
        ACTIONS.put("players.gamemode", Rights::gameMode);
        ACTIONS.put("players.teleport", Rights::teleport);
        ACTIONS.put("players.whitelist", Rights::whitelist);
        ACTIONS.put("players.mute", Rights::mute);
        ACTIONS.put("players.freeze", Rights::freeze);
        ACTIONS.put("players.warn", Rights::warn);
        ACTIONS.put("players.reports", Rights::reports);
    }

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        platform.players.join("Admin");
        platform.players.join("Builder");
    }

    private PlayerInfo holding(String only) {
        PlayerInfo moderator = platform.players.join("Moderator");
        List<String> denied = new ArrayList<>(
                List.of("admin", "settings", "announcements", "backups", "bans", "players", "restart", "maintenance"));
        ACTIONS.keySet().stream().filter(node -> !node.equals(only)).forEach(denied::add);
        denied.add("players.inventory");
        platform.deniedNodesFor.put(moderator.id(), denied);
        return moderator;
    }

    private PlayersView panelOf(PlayerInfo player) {
        assertThat(platform.commands.run(COMMAND, player, Map.of()).isSuccess()).isTrue();
        return platform.controlPanel.lastContent.players().orElseThrow();
    }

    @Test
    void oneSubNodeOpensThePanelOnThePlayersPageWithThatActionOnly() {
        ACTIONS.forEach((node, right) -> {
            PlayerInfo moderator = holding(node);

            PlayersView view = panelOf(moderator);

            assertThat(right.test(view.rights())).as(node).isTrue();
            ACTIONS.forEach((other, otherRight) -> {
                if (!other.equals(node)) {
                    assertThat(otherRight.test(view.rights()))
                            .as(node + " must not give " + other)
                            .isFalse();
                }
            });
            assertThat(view.rights().ban()).as(node + " gives no ban").isFalse();
            assertThat(view.rights().groups()).as(node + " gives no groups").isFalse();
            assertThat(view.list()).as(node).extracting(PlayersView.Entry::name).contains("Builder");
            platform.players.leave(moderator);
        });
    }

    @Test
    void theButtonsForWhatNeedsThePlayersNodeAreNotOfferedWithoutIt() {
        PlayersView view = panelOf(holding("players.kick"));

        assertThat(view.rights().inspect()).isFalse();
        assertThat(view.chat().lines()).isEmpty();
        assertThat(view.recentChat()).isEmpty();
    }

    @Test
    void thePlayersNodeStillOffersThem() {
        PlayerInfo moderator = platform.players.join("Moderator");
        platform.deniedNodesFor.put(moderator.id(), List.of("admin", "settings", "bans"));

        assertThat(panelOf(moderator).rights().inspect()).isTrue();
    }

    @Test
    void theKickReachedThroughThePanelWorks() {
        PlayerInfo moderator = holding("players.kick");
        PlayersView view = panelOf(moderator);
        PlayerInfo builder = platform.players.findByName("Builder").orElseThrow();
        platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin"));

        assertThat(view.kick(builder.id().value().toString(), "").isSuccess()).isTrue();
        assertThat(platform.admin.kicked).isNotEmpty();
    }

    @Test
    void nobodyWithNoPlayersNodeAtAllStillGetsNoPlayersPage() {
        PlayerInfo guest = platform.players.join("Guest");
        List<String> denied = new ArrayList<>(
                List.of("admin", "settings", "announcements", "backups", "bans", "players", "restart", "maintenance"));
        denied.addAll(ACTIONS.keySet());
        denied.add("players.inventory");
        platform.deniedNodesFor.put(guest.id(), denied);

        platform.commands.run(COMMAND, guest, Map.of());

        assertThat(platform.controlPanel.lastContent == null
                        || platform.controlPanel.lastContent.players().isEmpty())
                .isTrue();
    }
}
