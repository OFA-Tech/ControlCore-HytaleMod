package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.api.Clash.Contender;
import net.ofatech.controlcore.api.ClashesApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HealthApi;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ClashesRuntimeTest extends RuntimeTestBase {

    private static final String LORD = "vampires:lord";
    private static final String LINE = "\"Blood Addon\" wins over \"Night Addon\" (same priority, first by mod id)";

    private ClashesApi clashes;
    private AddonTable<String> races;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        clashes = ControlCoreApi.get().clashes();
        races = clashes.table("helixcore:races", Text.of("Races"));
    }

    @Test
    void everyOrderOfRegisteringGivesTheSameWinner() {
        Map<String, Integer> priorities = Map.of("night-addon", 0, "blood-addon", 0, "late-addon", 5);
        List<List<String>> orders = List.of(
                List.of("night-addon", "blood-addon", "late-addon"),
                List.of("night-addon", "late-addon", "blood-addon"),
                List.of("blood-addon", "night-addon", "late-addon"),
                List.of("blood-addon", "late-addon", "night-addon"),
                List.of("late-addon", "night-addon", "blood-addon"),
                List.of("late-addon", "blood-addon", "night-addon"));

        for (int i = 0; i < orders.size(); i++) {
            String entry = "vampires:lord" + i;
            orders.get(i).forEach(mod -> races.put(mod, entry, priorities.get(mod), mod));

            assertThat(races.find(entry)).as("%s", orders.get(i)).contains("late-addon");
        }
        assertThat(clashes.list()).hasSize(6).allSatisfy(clash -> {
            assertThat(clash.winner()).isEqualTo(new Contender("late-addon", 5));
            assertThat(clash.losers())
                    .containsExactly(new Contender("blood-addon", 0), new Contender("night-addon", 0));
        });
    }

    @Test
    void theLoserTakesOverWhenTheWinnerIsTakenOut() {
        races.put("night-addon", LORD, 0, "night");
        Subscription winner = races.put("blood-addon", LORD, 0, "blood");

        winner.close();

        assertThat(races.find(LORD)).contains("night");
        assertThat(clashes.list()).isEmpty();
    }

    @Test
    void theSameModAgainReplacesItsOwnEntryAndIsNoClash() {
        Subscription old = races.put("blood-addon", LORD, 5, "old");
        Subscription current = races.put(" Blood-Addon", LORD, 0, "new");

        assertThat(races.find(LORD)).contains("new");
        assertThat(clashes.list()).isEmpty();

        old.close();
        assertThat(races.find(LORD))
                .as("closing a replaced entry changes nothing")
                .contains("new");

        current.close();
        assertThat(races.find(LORD)).isEmpty();
        assertThat(races.all()).isEmpty();
    }

    @Test
    void allGivesTheWinnersInIdOrder() {
        races.put("night-addon", "b:two", 0, "two");
        races.put("night-addon", "a:one", 0, "loser");
        races.put("night-addon", "c:three", 0, "three");
        races.put("blood-addon", "a:one", 0, "one");

        assertThat(races.all().keySet()).containsExactly("a:one", "b:two", "c:three");
        assertThat(races.all()).containsEntry("a:one", "one");
    }

    @Test
    void theSameTableIdGivesTheSameTableAndOtherTablesStayApart() {
        races.put("night-addon", LORD, 0, "race");

        assertThat(clashes.<String>table("helixcore:races", Text.of("Other name"))
                        .find(LORD))
                .contains("race");
        assertThat(clashes.<String>table("helixcore:clans", Text.of("Clans")).find(LORD))
                .isEmpty();
    }

    @Test
    void upperAndLowerCaseAreTheSameId() {
        races.put("night-addon", "Vampires:Lord", 0, "night");
        Subscription blood = races.put("blood-addon", " vampires:lord", 0, "blood");

        assertThat(clashes.list()).extracting(Clash::entryId).containsExactly(LORD);
        assertThat(races.find("VAMPIRES:LORD")).contains("blood");
        assertThat(races.all()).containsOnlyKeys(LORD);
        assertThat(clashes.<String>table("HelixCore:Races", Text.of("Races")).find(LORD))
                .contains("blood");

        blood.close();
        assertThat(races.find(LORD)).contains("night");
    }

    @Test
    void badInputIsRefused() {
        assertThatThrownBy(() -> clashes.table("races", Text.of("Races"))).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> races.put(" ", LORD, 0, "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> races.put("blood-addon", "", 0, "x")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> races.put("blood-addon", LORD, 0, null)).isInstanceOf(DomainException.class);
    }

    @Test
    void clashesFoundWhileStartingAreLoggedOnceWhenTheServerHasStarted() {
        races.put("night-addon", LORD, 0, "night");
        races.put("blood-addon", LORD, 0, "blood");
        assertThat(logged()).isEmpty();

        platform.connectedPublisher.publish(new ServerStarted());
        platform.connectedPublisher.publish(new ServerStarted());

        assertThat(logged()).singleElement().asString().endsWith("Clash in Races, entry vampires:lord: " + LINE);
    }

    @Test
    void laterClashesAreLoggedWhenTheyHappenAndOnlyWhenTheyChange() {
        platform.connectedPublisher.publish(new ServerStarted());
        races.put("night-addon", LORD, 0, "night");
        assertThat(logged()).isEmpty();

        Subscription blood = races.put("blood-addon", LORD, 0, "blood");
        races.put("night-addon", LORD, 0, "night again");
        assertThat(logged()).hasSize(1);

        blood.close();
        races.put("blood-addon", LORD, 0, "blood");
        assertThat(logged()).as("gone and back is a new clash").hasSize(2);
    }

    @Test
    void everyLoserIsShownWithItsOwnReason() {
        races.put("blood-addon", LORD, 5, "blood");
        races.put("night-addon", LORD, 5, "night");
        races.put("old-addon", LORD, 0, "old");

        assertThat(reply())
                .contains("Races", LORD, "\"Night Addon\" (same priority, first by mod id)")
                .contains("\"Old Addon\" (higher priority)");
    }

    @Test
    void adminsSeeClashesOnTheHealthPageAndWithTheCommand() {
        assertThat(reply()).isEqualTo("No two mods add the same thing.");
        assertThat(section().lines())
                .singleElement()
                .satisfies(line -> assertThat(line.warning()).isFalse());

        races.put("night-addon", LORD, 0, "night");
        races.put("blood-addon", LORD, 0, "blood");

        assertThat(reply()).contains("Races").contains(LORD).contains(LINE);
        assertThat(section().lines()).singleElement().satisfies(line -> {
            assertThat(line.label()).isEqualTo("Races");
            assertThat(line.value()).contains(LORD).contains(LINE);
            assertThat(line.warning()).isTrue();
        });
    }

    @Test
    void onlyAdminsSeeClashes() {
        races.put("night-addon", LORD, 0, "night");
        races.put("blood-addon", LORD, 0, "blood");
        PlayerInfo player = platform.players.join("Player");
        assertThat(clashes.actingFor(player.id()).list()).hasSize(1);

        platform.deniedNodes.add("settings");
        platform.deniedNodes.add("admin");

        assertThat(clashes.actingFor(player.id()).list()).isEmpty();
        assertThat(platform.commands.run("cc-clashes", player, Map.of()).isFailure())
                .isTrue();
        assertThat(clashes.list()).extracting(Clash::entryId).containsExactly(LORD);
    }

    private List<String> logged() {
        return platform.log.lines.stream()
                .filter(line -> line.contains("Clash in "))
                .toList();
    }

    private String reply() {
        return platform.commands
                .runAsConsole("cc-clashes", Map.of())
                .value()
                .text()
                .orElse("");
    }

    private HealthApi.Section section() {
        return ControlCoreApi.get().health().sections().stream()
                .filter(one -> one.title().equals("Clashes"))
                .findFirst()
                .orElseThrow();
    }
}
