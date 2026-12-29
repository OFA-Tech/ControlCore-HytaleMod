package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.ports.game.Spawns;
import net.ofatech.controlcore.domain.ports.game.Warps;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A player the game hides from a viewer looks to that viewer exactly as they did while really offline. */
class HiddenPlayersRuntimeTest extends RuntimeTestBase {

    private PlayerInfo seer;
    private PlayerInfo blind;
    private PlayerInfo ghost;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        seer = join("Seer");
        blind = join("Blind");
        for (PlayerInfo staff : List.of(seer, blind)) {
            platform.commandPermissions.grantWarps(staff.id());
            platform.commandPermissions.grantSpawn(staff.id());
        }
        platform.warps.warps.put("hub", new Warps.Warp("hub", "default", 1, 2, 3, "Someone"));
        platform.spawns.spawns.put("default", new Spawns.Spawn("default", 1, 1, 2, 3));
        ghost = join("Ghost");
        platform.clock.now = platform.clock.now.plus(Duration.ofHours(1));
        leave(ghost);
        platform.clock.now = platform.clock.now.plus(Duration.ofHours(1));
    }

    private PlayerInfo join(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.connectedPublisher.publish(new PlayerJoined(player));
        return player;
    }

    private void leave(PlayerInfo player) {
        platform.connectedPublisher.publish(new PlayerLeft(player));
        platform.players.leave(player);
    }

    private void ghostReturnsHiddenFromBlind() {
        join("Ghost");
        platform.players.hidden.put(blind.id(), ghost.id());
        platform.admin.inventories.put(
                ghost.id(),
                List.of(new net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Item("hotbar", 0, "Rock", 3)));
        platform.tuning.worlds.put(ghost.id(), "default");
        platform.context.put(
                ghost.id(),
                new net.ofatech.controlcore.domain.ports.game.PlayerContext.Context("default", "Adventure", true));
        platform.spawns.inWorld.put(ghost.id(), "default");
        platform.connectedPublisher.publish(
                new net.ofatech.controlcore.domain.event.PlayerEnteredWorld(ghost, "default"));
        platform.clock.now = platform.clock.now.plus(Duration.ofMinutes(5));
        platform.chat.say(ghost.id(), "Ghost", "still here");
    }

    private PlayersView view(PlayerInfo viewer) {
        platform.commands.run(COMMAND, viewer, Map.of());
        return platform.controlPanel.lastContent.players().orElseThrow();
    }

    private String id() {
        return ghost.id().value().toString();
    }

    private PlayersView.Entry entry(PlayerInfo viewer) {
        return view(viewer).list().stream()
                .filter(found -> found.name().equals("Ghost"))
                .findFirst()
                .orElseThrow();
    }

    private Object listRow(PlayerInfo viewer) {
        return entry(viewer);
    }

    private Object profile(PlayerInfo viewer) {
        return view(viewer).profile(id()).join().value();
    }

    private Object details(PlayerInfo viewer) {
        return view(viewer).details(id()).join().value();
    }

    @Test
    void thePlayersListProfileAndDetailsShowThemAsWhenTheyWereOffline() {
        Object row = listRow(blind);
        Object profile = profile(blind);
        Object details = details(blind);

        ghostReturnsHiddenFromBlind();

        assertThat(listRow(blind)).isEqualTo(row);
        assertThat(profile(blind)).isEqualTo(profile);
        assertThat(details(blind)).isEqualTo(details);
        assertThat(entry(seer).online()).isTrue();
        assertThat(profile(seer)).isNotEqualTo(profile);
        assertThat(details(seer).toString()).contains("still here");
    }

    @Test
    void liveDetailsMovementAndInventory() {
        ghostReturnsHiddenFromBlind();

        assertThat(view(blind).live(id()).toCompletableFuture().join()).isEmpty();
        assertThat(view(blind).movement(id()).toString()).contains("Players.NotOnline");
        assertThat(view(blind).inventory(id()).join().value().readable()).isFalse();
        assertThat(view(seer).live(id()).toCompletableFuture().join()).isPresent();
        assertThat(view(seer).movement(id()).toString()).doesNotContain("Players.NotOnline");
        assertThat(view(seer).inventory(id()).join().value().readable()).isTrue();
    }

    @Test
    void recentChatLeavesThemOut() {
        ghostReturnsHiddenFromBlind();

        var api = ControlCoreApi.get().players();
        assertThat(view(blind).chat().toString()).doesNotContain("still here");
        assertThat(view(blind).recentChat()).isEmpty();
        assertThat(api.actingFor(blind.id()).recentChat()).isEmpty();
        assertThat(view(seer).chat().toString()).contains("still here");
        assertThat(view(seer).recentChat()).hasSize(1);
        assertThat(api.actingFor(seer.id()).recentChat()).hasSize(1);
    }

    private List<String> actions(PlayerInfo viewer) {
        PlayersView view = view(viewer);
        var world = ControlCoreApi.get().world().actingFor(viewer.id());
        var notice = platform.controlPanel.lastContent.automation().orElseThrow();
        return List.of(
                view.kick(id(), "why").toString(),
                view.toggleGameMode(id()).join().toString(),
                view.teleportTo(id()).join().toString(),
                view.bring(id()).join().toString(),
                view.openInventory(id()).join().toString(),
                view.freeze("Ghost", true).join().toString(),
                view.freeze("Ghost", false).join().toString(),
                world.warps().go(ghost.id(), "hub").join().toString(),
                world.spawn().go(ghost.id(), "").join().toString(),
                notice.send(new net.ofatech.controlcore.domain.model.automation.AutomationView.Notice(
                                "Ghost", "toast", "info", "", "hi"))
                        .toString(),
                notice.send(new net.ofatech.controlcore.domain.model.automation.AutomationView.Notice(
                                id(), "warning", "info", "0", "hi"))
                        .toString());
    }

    @Test
    void staffActionsAnswerAsForAnOfflinePlayer() {
        List<String> offline = actions(blind);

        ghostReturnsHiddenFromBlind();

        assertThat(actions(blind)).containsExactlyElementsOf(offline);
        assertThat(platform.admin.kicked).isEmpty();
        assertThat(platform.admin.teleports).isEmpty();
        assertThat(platform.warps.moved).isEmpty();
        assertThat(platform.spawns.moved).isEmpty();
        List<String> seen = actions(seer);
        for (int i = 0; i < seen.size(); i++) {
            if (i != 6) { // Unfreezing answers the same whether they are on or off.
                assertThat(seen.get(i)).as("action %s", i).isNotEqualTo(offline.get(i));
            }
        }
    }

    @Test
    void banAndMuteAnswerAsForAnOfflinePlayer() {
        List<String> offline = sanctions(blind);

        ghostReturnsHiddenFromBlind();

        assertThat(sanctions(blind)).containsExactlyElementsOf(offline);
    }

    private List<String> sanctions(PlayerInfo viewer) {
        return List.of(
                view(viewer).ban(id(), "", "why").join().toString(),
                view(viewer).unban(id()).toString(),
                view(viewer).mute(id(), "", true).join().toString(),
                view(viewer).mute(id(), "", false).join().toString());
    }

    @Test
    void theRecipientPickerLeavesThemOut() {
        ghostReturnsHiddenFromBlind();

        view(blind);
        assertThat(platform.controlPanel.lastContent.automation().orElseThrow().noticeTargets())
                .noneMatch(choice -> choice.label().equals("Ghost"));
        view(seer);
        assertThat(platform.controlPanel.lastContent.automation().orElseThrow().noticeTargets())
                .anyMatch(choice -> choice.label().equals("Ghost"));
    }

    @Test
    void aWarningStepThatNeedsThemOnlineDoesNotRunForSomeoneWhoCannotSeeThem() {
        service(net.ofatech.controlcore.domain.ports.config.SettingStore.class)
                .put(new SettingId("controlcore", "warning-steps"), "1 kick, 2 kick");
        ghostReturnsHiddenFromBlind();
        var moderation = ControlCoreApi.get().moderation();

        var unseen = moderation.actingFor(blind.id()).warn(ghost.id(), "reason").value();

        assertThat(unseen.warning().stepStatus().name()).isEqualTo("FAILED");
        assertThat(platform.admin.kicked).isEmpty();
        var seen = moderation.actingFor(seer.id()).warn(ghost.id(), "reason").value();
        assertThat(platform.admin.kicked).hasSize(1);
        assertThat(seen.count()).isEqualTo(2);
    }

    @Test
    void sessionsShowThemAsOffline() {
        var sessions = ControlCoreApi.get().sessions();
        var before = sessions.actingFor(blind.id()).find(ghost.id());

        ghostReturnsHiddenFromBlind();

        var asBlind = sessions.actingFor(blind.id());
        assertThat(asBlind.find(ghost.id())).isEqualTo(before);
        assertThat(asBlind.online()).extracting(session -> session.name()).doesNotContain("Ghost");
        assertThat(asBlind.world(ghost.id())).isEmpty();
        assertThat(asBlind.inCombat(ghost.id())).isFalse();
        var asSeer = sessions.actingFor(seer.id());
        assertThat(asSeer.find(ghost.id()).orElseThrow().onlineSince()).isPresent();
        assertThat(asSeer.online()).extracting(session -> session.name()).contains("Ghost");
        assertThat(asSeer.world(ghost.id())).isPresent();
        assertThat(asSeer.inCombat(ghost.id())).isTrue();
    }

    @Test
    void theServerAndThePlayerThemselvesSeeThemAsBefore() {
        ghostReturnsHiddenFromBlind();
        platform.players.hidden.put(ghost.id(), ghost.id());

        var sessions = ControlCoreApi.get().sessions();
        assertThat(sessions.find(ghost.id()).orElseThrow().onlineSince()).isPresent();
        assertThat(sessions.actingFor(ghost.id()).find(ghost.id()).orElseThrow().onlineSince())
                .isPresent();
        assertThat(ControlCoreApi.get().players().recentChat()).hasSize(1);
        assertThat(ControlCoreApi.get()
                        .world()
                        .spawn()
                        .go(ghost.id(), "")
                        .join()
                        .isSuccess())
                .isTrue();
    }
}
