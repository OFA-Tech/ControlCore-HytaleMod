package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayersApi;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.DeathRules.Outcome;
import net.ofatech.controlcore.domain.model.players.DeathRules.Source;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class PlayerDeathRulesRuntimeTest extends RuntimeTestBase {

    private static final String COMMAND_NAME = "cc-death-rule";
    private static final String KEY = "players.death-rule";

    private final PlayerId ghost = PlayerId.of(UUID.randomUUID());
    private PlayerInfo admin;
    private PlayerInfo moderator;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        moderator = platform.players.join("Moderator");
        platform.deniedNodesFor.put(moderator.id(), List.of("settings", "admin"));
        platform.bans.known.put("ghost", ghost);
    }

    private PlayersView viewFor(PlayerInfo viewer) {
        platform.commands.run(COMMAND, viewer, Map.of());
        return platform.controlPanel.lastContent.players().orElseThrow();
    }

    private Result<Reply> command(String rule, Map<String, Object> options) {
        Map<String, Object> args = new java.util.HashMap<>(options);
        args.put("player", "Ghost");
        args.put("rule", rule);
        return platform.commands.run(COMMAND_NAME, admin, args);
    }

    @Test
    void anAdminSetsItForAnOfflinePlayerAndForThemselves() {
        assertThat(command("keep", Map.of()).isSuccess()).isTrue();
        assertThat(platform.playerData.get(ghost, KEY)).contains("keep");

        PlayersView view = viewFor(admin);
        assertThat(view.setDeathRule("Admin", DeathRule.DROP).join().isSuccess())
                .isTrue();
        assertThat(view.deathRule(admin.id().value().toString()).join().value()).isEqualTo(DeathRule.DROP);
    }

    @Test
    void customTakesPercentagesAndFallsBackToTheGamesOwn() {
        assertThat(command("custom", Map.of()).isSuccess()).isTrue();
        assertThat(platform.playerData.get(ghost, KEY)).contains("custom:50:10");

        assertThat(command("custom", Map.of("items", "25", "wear", "0")).isSuccess())
                .isTrue();
        assertThat(platform.playerData.get(ghost, KEY)).contains("custom:25:0");
    }

    @Test
    void customKeepsTheSavedPercentagesThatAreLeftOut() {
        command("custom", Map.of("items", "25", "wear", "5"));

        assertThat(command("custom", Map.of("wear", "7")).isSuccess()).isTrue();
        assertThat(platform.playerData.get(ghost, KEY)).contains("custom:25:7");
        assertThat(command("custom", Map.of()).error().code()).isEqualTo("Players.NothingToDo");
        assertThat(platform.playerData.get(ghost, KEY)).contains("custom:25:7");
    }

    @Test
    void modsHearOfAChangeOnlyAfterItIsFinished() throws Exception {
        List<Boolean> finished = new java.util.concurrent.CopyOnWriteArrayList<>();
        PlayersApi players = ControlCoreApi.get().players();
        ControlCoreApi.get().events().subscribe(ChangeRecorded.class, event -> {
            if (!finished.isEmpty()) {
                return;
            }
            finished.add(false);
            // Another thread can only change a rule here when the first change no longer holds the lock.
            var other = java.util.concurrent.CompletableFuture.supplyAsync(
                    () -> players.setDeathRule("Admin", "keep", 0, 0).join());
            try {
                finished.add(other.get(5, java.util.concurrent.TimeUnit.SECONDS).isSuccess());
            } catch (Exception e) {
                finished.add(false);
            }
        });

        command("keep", Map.of());

        assertThat(finished).containsExactly(false, true);
    }

    @Test
    void defaultRemovesTheStoredRule() {
        command("keep", Map.of());

        assertThat(command("default", Map.of()).isSuccess()).isTrue();

        assertThat(platform.playerData.get(ghost, KEY)).isEmpty();
    }

    @Test
    void wrongInputIsRefusedAndChangesNothing() {
        assertThat(command("maybe", Map.of()).error().code()).isEqualTo("Players.BadChoice");
        assertThat(command("custom", Map.of("items", "101")).error().code()).isEqualTo("Players.BadPercent");
        assertThat(command("custom", Map.of("wear", "x")).error().code()).isEqualTo("Players.BadPercent");
        assertThat(command("keep", Map.of("items", "10")).error().code()).isEqualTo("Players.PercentNeedsCustom");
        assertThat(platform.playerData.get(ghost, KEY)).isEmpty();
    }

    @Test
    void theSameRuleAgainIsNothingToDo() {
        command("keep", Map.of());
        int before = platform.changeLog.records.size();

        assertThat(command("keep", Map.of()).error().code()).isEqualTo("Players.NothingToDo");
        assertThat(platform.changeLog.records).hasSize(before);
    }

    @Test
    void aModeratorIsRefusedEverywhere() {
        command("keep", Map.of());
        ChangeRecord change = platform.changeLog.records.getLast();

        assertThat(viewFor(moderator)
                        .setDeathRule("Ghost", DeathRule.DROP)
                        .join()
                        .error()
                        .code())
                .isEqualTo("Players.AdminsOnly");
        assertThat(platform.commands
                        .run(COMMAND_NAME, moderator, Map.of("player", "Ghost", "rule", "drop"))
                        .error()
                        .code())
                .isEqualTo("Players.AdminsOnly");
        assertThat(ControlCoreApi.get()
                        .players()
                        .actingFor(moderator.id())
                        .setDeathRule("Ghost", "drop", 0, 0)
                        .join()
                        .error()
                        .code())
                .isEqualTo("Players.AdminsOnly");
        platform.commands.run("cc-rollback", moderator, Map.of("change", (int) change.id()));

        assertThat(platform.playerData.get(ghost, KEY)).contains("keep");
    }

    @Test
    void rollbackPutsTheOldRuleBack() {
        command("custom", Map.of("items", "25", "wear", "5"));
        command("drop", Map.of());
        ChangeRecord change = platform.changeLog.records.getLast();

        platform.commands.run("cc-rollback", admin, Map.of("change", (int) change.id()));

        assertThat(platform.playerData.get(ghost, KEY)).contains("custom:25:5");
    }

    @Test
    void anUnreadableStoredRuleActsAsDefaultAndIsLoggedOnce() {
        platform.playerData.put(ghost, KEY, "junk");
        PlayersApi players = ControlCoreApi.get().players();

        assertThat(players.deathRule("Ghost").join().value()).isEqualTo(new PlayersApi.DeathRule("default", 0, 0));
        players.deathRule("Ghost").join();

        assertThat(platform.log.lines.stream().filter(line -> line.contains("saved death rule of " + ghost)))
                .hasSize(1);
    }

    private void set(String id, String value) {
        assertThat(platform.commands
                        .run("cc-set", admin, Map.of("id", id, "value", value))
                        .isSuccess())
                .isTrue();
    }

    private Outcome death(boolean gameKeepsItems) {
        return platform.deaths.rules.outcome(ghost, "default", gameKeepsItems);
    }

    @Test
    void aDeathAsksThePlayerThenTheWorldThenTheServer() {
        assertThat(death(false)).isEqualTo(new Outcome(Source.GAME, DeathRule.DEFAULT));

        set("server:death-rule", "custom");
        set("server:death-items-lost", "20");
        assertThat(death(false)).isEqualTo(new Outcome(Source.SERVER, DeathRule.custom(20, 10)));
        assertThat(death(true)).isEqualTo(new Outcome(Source.GAME, DeathRule.DEFAULT));

        set("world:default.death-rule", "drop");
        assertThat(death(true)).isEqualTo(new Outcome(Source.WORLD, DeathRule.DROP));

        command("keep", Map.of());
        assertThat(death(false)).isEqualTo(new Outcome(Source.PLAYER, DeathRule.KEEP));
    }

    @Test
    void aDeathInAnUnknownWorldStillUsesTheServerRule() {
        set("server:death-rule", "keep");

        assertThat(platform.deaths.rules.outcome(ghost, "gone", false))
                .isEqualTo(new Outcome(Source.SERVER, DeathRule.KEEP));
    }

    @Test
    void theApiSetsAndReadsTheRule() {
        PlayersApi players = ControlCoreApi.get().players();

        assertThat(players.setDeathRule("Ghost", "custom", 30, 20).join().isSuccess())
                .isTrue();
        assertThat(players.deathRule("Ghost").join().value()).isEqualTo(new PlayersApi.DeathRule("custom", 30, 20));
        assertThat(players.setDeathRule("Ghost", "custom", 101, 0)
                        .join()
                        .error()
                        .code())
                .isEqualTo("Players.BadPercent");
        assertThat(players.list(PlayersApi.Filter.ALL, ghost.value().toString()))
                .hasSize(1);
    }
}
