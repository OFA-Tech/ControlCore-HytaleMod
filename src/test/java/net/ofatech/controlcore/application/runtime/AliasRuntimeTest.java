package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.AliasesApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class AliasRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        platform.commandPaths.command("warp").sub("go");
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
    }

    @Test
    void anAdminAddsListsAndRemovesAnAlias() {
        ok(add("Home", "/warp go spawn"));

        assertThat(platform.aliases.targets).containsExactly(Map.entry("home", "warp go spawn"));
        assertThat(ok(run("cc-aliases", Map.of()))).contains("/home", "/warp go spawn");

        ok(run("cc-alias-remove", Map.of("name", "HOME")));

        assertThat(platform.aliases.targets).isEmpty();
        assertThat(api().list()).isEmpty();
    }

    @Test
    void aNameInUseAnotherAliasAndAMissingCommandAreRefused() {
        platform.commandPaths.command("home");
        assertThat(code(add("home", "warp go"))).isEqualTo("Aliases.NameTaken");
        assertThat(code(add("h m", "warp go"))).isEqualTo("Aliases.BadName");
        assertThat(code(add("x", "nothing here"))).isEqualTo("Aliases.NoTarget");

        ok(add("h", "warp go"));

        assertThat(code(add("h", "warp go"))).isEqualTo("Aliases.NameTaken");
        assertThat(code(add("hh", "h"))).isEqualTo("Aliases.TargetIsAlias");
        assertThat(platform.aliases.targets).containsOnlyKeys("h");
    }

    @Test
    void aNameTheGameRefusesIsAnErrorAndIsNotSaved() {
        platform.aliases.refuses = true;

        assertThat(code(add("h", "warp go"))).isEqualTo("Aliases.Refused");
        assertThat(api().list()).isEmpty();
    }

    @Test
    void onlyAdminsMayUseTheCommandsAndTheApi() {
        ok(add("h", "warp go"));
        PlayerInfo keeper = platform.players.join("Keeper");
        platform.deniedNodesFor.put(keeper.id(), List.of("settings", "admin"));

        assertThat(code(platform.commands.run("cc-alias-add", keeper, Map.of("name", "k", "command", "warp"))))
                .isEqualTo("Aliases.Forbidden");
        assertThat(code(platform.commands.run("cc-aliases", keeper, Map.of()))).isEqualTo("Aliases.Forbidden");
        assertThat(api().actingFor(keeper.id()).list()).isEmpty();
        assertThat(api().actingFor(keeper.id()).remove("h").isFailure()).isTrue();
        assertThat(platform.aliases.targets).containsOnlyKeys("h");
    }

    @Test
    void theLimitIsASetting() {
        ok(run("cc-set", Map.of("id", "controlcore:aliases-max", "value", "1")));
        ok(add("a", "warp"));

        assertThat(code(add("b", "warp"))).isEqualTo("Aliases.TooMany");
    }

    @Test
    void aSavedAliasWaitsForItsTargetAndComesBackAtServerStart() {
        ok(add("h", "warp go"));
        platform.commandPaths.remove("warp");
        platform.connectedPublisher.publish(new ServerStarted());

        assertThat(platform.aliases.targets).isEmpty();
        assertThat(api().list()).extracting(AliasesApi.Alias::working).containsExactly(false);

        platform.commandPaths.command("warp").sub("go");
        platform.connectedPublisher.publish(new ServerStarted());

        assertThat(platform.aliases.targets).containsOnlyKeys("h");
    }

    @Test
    void addingAndRemovingCanBeUndoneFromHistory() {
        ok(add("h", "warp go"));
        ok(run("cc-rollback", Map.of("change", newestHistoryId())));

        assertThat(platform.aliases.targets).isEmpty();

        ok(run("cc-rollback", Map.of("change", newestHistoryId())));

        assertThat(platform.aliases.targets).containsEntry("h", "warp go");
    }

    @Test
    void aStoppedPlayerCannotGetThroughAnAlias() {
        ok(add("h", "warp go"));
        PlayerInfo sam = platform.players.join("Sam");
        platform.deniedNodesFor.put(sam.id(), List.of("settings", "admin"));
        assertThat(platform.aliases.mayRun.test(sam.id(), "warp go")).isTrue();

        ControlCoreApi.get().playerActs().guard("test:stop", (who, act) -> !who.equals(sam.id()), java.util.Set.of());

        assertThat(platform.aliases.mayRun.test(sam.id(), "warp go")).isFalse();
    }

    private static int newestHistoryId() {
        return Math.toIntExact(ControlCoreApi.get()
                .history()
                .list(java.util.Optional.empty(), "", 1)
                .getFirst()
                .id());
    }

    private Result<Reply> add(String name, String command) {
        return run("cc-alias-add", Map.of("name", name, "command", command));
    }

    private Result<Reply> run(String name, Map<String, Object> args) {
        return platform.commands.run(name, admin, args);
    }

    private static AliasesApi api() {
        return ControlCoreApi.get().aliases();
    }

    private static String ok(Result<Reply> result) {
        assertThat(result.isSuccess()).as("%s", result).isTrue();
        return result.value().text().orElse("");
    }

    private static String code(Result<?> result) {
        return result.error().code();
    }
}
