package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayersApi;
import net.ofatech.controlcore.domain.event.PlayerEnteredWorld;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OpenInventoryRuntimeTest extends RuntimeTestBase {

    private static final String COMMAND_NAME = "cc-inventory-open";

    private PlayerInfo admin;
    private PlayerInfo moderator;
    private PlayerInfo builder;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        moderator = platform.players.join("Moderator");
        builder = platform.players.join("Builder");
        platform.deniedNodesFor.put(moderator.id(), List.of("settings", "admin"));
        platform.deniedNodesFor.put(builder.id(), List.of("settings", "admin", "players", "bans"));
    }

    private Result<Reply> open(PlayerInfo viewer, String player) {
        return platform.commands.run(COMMAND_NAME, viewer, Map.of("player", player));
    }

    @Test
    void theCommandAndTheApiOpenItForTheOneWhoAsked() {
        assertThat(open(moderator, "Builder").value().text().orElseThrow()).contains("Builder");
        PlayersApi asAdmin = ControlCoreApi.get().players().actingFor(admin.id());
        assertThat(asAdmin.openInventory("Builder").join().isSuccess()).isTrue();

        assertThat(platform.admin.opened)
                .containsExactly(moderator.id() + "->" + builder.id(), admin.id() + "->" + builder.id());
    }

    @Test
    void itFollowsTheInventoryPermissionAndProtectsAdmins() {
        assertThat(open(moderator, "Admin").error().code()).isEqualTo("Players.ProtectedAdmin");
        assertThat(open(builder, "Moderator").error().code()).isEqualTo("Players.Forbidden");
        platform.deniedNodesFor.put(moderator.id(), List.of("settings", "admin", "players.inventory"));
        assertThat(open(moderator, "Builder").error().code()).isEqualTo("Players.Forbidden");

        assertThat(platform.admin.opened).isEmpty();
    }

    @Test
    void itNeedsAPlayerWhoLooksAndOneWhoIsOnline() {
        assertThat(platform.commands
                        .runAsConsole(COMMAND_NAME, Map.of("player", "Builder"))
                        .error()
                        .code())
                .isEqualTo("Commands.PlayersOnly");
        assertThat(ControlCoreApi.get()
                        .players()
                        .openInventory("Builder")
                        .join()
                        .error()
                        .code())
                .isEqualTo("Players.PlayersOnly");
        platform.commands.runAsConsole("cc-whitelist-add", Map.of("player", "Builder"));
        platform.players.leave(builder);
        assertThat(open(admin, builder.id().value().toString()).error().code()).isEqualTo("Players.NotOnline");

        assertThat(platform.admin.opened).isEmpty();
    }

    @Test
    void anotherWorldAndAFailureAreToldApart() {
        platform.admin.look = PlayerAdmin.Look.OTHER_WORLD;
        assertThat(open(admin, "Builder").error().code()).isEqualTo("Players.OtherWorld");

        platform.admin.look = PlayerAdmin.Look.FAILED;
        assertThat(open(admin, "Builder").error().code()).isEqualTo("Players.Failed");
    }

    @Test
    void itClosesWhenAPlayerLeavesOrChangesWorld() {
        platform.admin.closed.clear();

        platform.connectedPublisher.publish(new PlayerEnteredWorld(builder, "nether"));
        platform.connectedPublisher.publish(new PlayerLeft(admin));

        assertThat(platform.admin.closed).containsExactly(builder.id(), admin.id());
    }
}
