package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.FrequenciesApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.domain.event.FrequencyChanged;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Frequencies that machines share: who sees one, who changes it, and that a private one stays private. */
class FrequenciesRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo owner;
    private PlayerInfo stranger;
    private FrequenciesApi frequencies;
    private ModRuntime next;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        owner = normal("Owner");
        stranger = normal("Stranger");
        frequencies = ControlCoreApi.get().frequencies();
    }

    @AfterEach
    void stopNext() {
        if (next != null) {
            next.shutdown();
        }
    }

    @Test
    void aPrivateOneIsForItsOwnerAndAdmins() {
        Frequency ores = make("Ores", false);
        Frequency gate = make("Gate", true);

        assertThat(frequencies.all()).containsExactlyInAnyOrder(ores, gate);
        assertThat(frequencies.visibleTo(stranger.id())).containsExactly(gate);
        assertThat(frequencies.visibleTo(owner.id())).containsExactlyInAnyOrder(ores, gate);
        assertThat(frequencies.visibleTo(admin.id())).containsExactlyInAnyOrder(ores, gate);
        assertThat(frequencies.mayUse(owner.id(), ores.id())).isTrue();
        assertThat(frequencies.mayUse(stranger.id(), ores.id())).isFalse();
        assertThat(frequencies.mayUse(stranger.id(), gate.id())).isTrue();

        FrequenciesApi theirs = frequencies.actingFor(stranger.id());
        assertThat(theirs.all()).containsExactly(gate);
        assertThat(theirs.visibleTo(owner.id())).containsExactly(gate);
        assertThat(theirs.find(ores.id())).isEmpty();
        assertThat(theirs.mayUse(owner.id(), ores.id())).isFalse();
    }

    @Test
    void onlyTheOwnerOrAnAdminChangesOne() {
        Frequency ores = make("Ores", false);
        Frequency gate = make("Gate", true);
        FrequenciesApi theirs = frequencies.actingFor(stranger.id());

        // A private one answers like one that is not there.
        assertThat(code(theirs.rename(ores.id(), "x"))).isEqualTo("Frequencies.Unknown");
        assertThat(code(theirs.delete(ores.id()))).isEqualTo("Frequencies.Unknown");
        assertThat(code(theirs.rename(gate.id(), "x"))).isEqualTo("Frequencies.Forbidden");
        assertThat(code(theirs.create(owner.id(), "Mine", true))).isEqualTo("Frequencies.Forbidden");
        ok(frequencies.actingFor(admin.id()).rename(ores.id(), "Metals"));
        ok(frequencies.actingFor(owner.id()).setPublic(gate.id(), false));
        assertThat(theirs.all()).isEmpty();
    }

    @Test
    void aNameIsTakenOnlyForTheSameOwner() {
        make("Ores", false);

        assertThat(code(frequencies.create(owner.id(), "ORES", true))).isEqualTo("Frequencies.NameTaken");
        ok(frequencies.create(stranger.id(), "Ores", false));
        assertThat(code(frequencies.create(owner.id(), "a\u202Eb", true))).isEqualTo("Frequencies.BadName");
        assertThat(code(frequencies.create(owner.id(), " ", true))).isEqualTo("Frequencies.BadName");
    }

    @Test
    void thirtyTwoEachAlsoWhenActingForThePlayer() {
        FrequenciesApi mine = frequencies.actingFor(owner.id());
        for (int n = 0; n < 32; n++) {
            ok(mine.create(owner.id(), "f" + n, false));
        }

        assertThat(code(mine.create(owner.id(), "more", false))).isEqualTo("Frequencies.Limit");
        assertThat(code(frequencies.create(owner.id(), "more", false))).isEqualTo("Frequencies.Limit");
        ok(frequencies.create(stranger.id(), "more", false));
    }

    @Test
    void nobodyElseReadsAPrivateOneInHistory() {
        List<FrequencyChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(FrequencyChanged.class, heard::add);
        Frequency ores = make("Ores", false);
        ok(frequencies.actingFor(owner.id()).rename(ores.id(), "Metals"));
        HistoryApi history = ControlCoreApi.get().history();
        long made = history.list(Optional.of(HistoryApi.Kind.FREQUENCY), "", 0)
                .getLast()
                .id();

        HistoryApi theirs = history.actingFor(stranger.id());
        assertThat(theirs.list(Optional.of(HistoryApi.Kind.FREQUENCY), "", 0)).isEmpty();
        assertThat(theirs.list(Optional.empty(), "Metals", 0)).isEmpty();
        assertThat(theirs.list(Optional.empty(), ores.id(), 0)).isEmpty();
        assertThat(code(theirs.rollback(made))).isEqualTo("History.Unknown");
        assertThat(history.actingFor(admin.id()).list(Optional.of(HistoryApi.Kind.FREQUENCY), "", 0))
                .hasSize(2);
        assertThat(heard).hasSize(2).containsOnly(new FrequencyChanged(ores.id()));
    }

    @Test
    void anAdminRollsBackADeletion() {
        Frequency ores = make("Ores", false);
        ok(frequencies.delete(ores.id()));
        HistoryApi history = ControlCoreApi.get().history().actingFor(admin.id());

        ok(history.rollback(history.list(Optional.of(HistoryApi.Kind.FREQUENCY), "", 0)
                .getFirst()
                .id()));

        assertThat(frequencies.find(ores.id())).contains(ores);
    }

    @Test
    void theyAreThereAfterARestartAndADeletedIdStaysGone() {
        Frequency ores = make("Ores", false);
        Frequency gate = make("Gate", true);
        ok(frequencies.delete(gate.id()));

        restart();

        assertThat(frequencies.all()).containsExactly(ores);
        assertThat(make("Gate", true).id()).isNotEqualTo(gate.id());
    }

    @Test
    void aFileThatCannotBeUnderstoodIsNotWrittenOver() throws IOException {
        Files.createDirectories(platform.frequencyFile.getParent());
        String broken = "{\"saveVersion\":1,\"data\":{\"frequencies\":[{\"id\":\"x\"}]}}";
        Files.writeString(platform.frequencyFile, broken);

        assertThat(code(frequencies.create(owner.id(), "Ores", false))).isEqualTo("Frequencies.Unreadable");
        assertThat(platform.frequencyFile).hasContent(broken);
    }

    @Test
    void aFileThatIsOnlyLockedIsReadAgain() throws IOException {
        Frequency ores = make("Ores", false);
        String kept = Files.readString(platform.frequencyFile);
        platform.lockedFiles.add(platform.frequencyFile.getFileName().toString());
        FakePlatform server = restart();
        List<FrequencyChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(FrequencyChanged.class, heard::add);

        assertThat(frequencies.find(ores.id())).isEmpty();
        assertThat(code(frequencies.create(owner.id(), "More", false))).isEqualTo("Frequencies.Unreadable");
        assertThat(platform.frequencyFile).hasContent(kept);
        server.lockedFiles.clear();
        server.clock.now = server.clock.now.plusSeconds(11);

        assertThat(frequencies.find(ores.id())).contains(ores);
        assertThat(heard).containsExactly(new FrequencyChanged(ores.id()));
        ok(frequencies.create(owner.id(), "More", false));
    }

    @Test
    void theCommandsSayNothingAboutOthersPrivateOnes() {
        run("cc-frequency-add", owner, Map.of("name", "Secret"));
        String id = frequencies.all().getFirst().id();

        assertThat(run("cc-frequencies", stranger)).doesNotContain("Secret", "Owner", id.substring(0, 8));
        for (String typed : List.of("Secret", id.substring(0, 8), id)) {
            assertThat(run("cc-frequency-rename", stranger, Map.of("frequency", typed, "name", "x")))
                    .isEqualTo("refused: Frequencies.Unknown");
        }
        assertThat(run("cc-frequencies", owner)).contains("Secret");
    }

    @Test
    void theCommandsMakeChangeAndDelete() {
        assertThat(run("cc-frequency-add", owner, Map.of("name", "Ores"))).contains("Ores");
        run("cc-frequency-public", owner, Map.of("frequency", "ores", "on", true));
        run("cc-frequency-rename", owner, Map.of("frequency", "Ores", "name", "Metals"));
        assertThat(frequencies.all())
                .singleElement()
                .satisfies(one -> assertThat(one.isPublic() + " " + one.name()).isEqualTo("true Metals"));

        assertThat(run("cc-frequency-delete", owner, Map.of("frequency", "Metals")))
                .contains("--confirm=confirm");
        assertThat(frequencies.all()).hasSize(1);
        run("cc-frequency-delete", owner, Map.of("frequency", "Metals", "confirm", "confirm"));
        assertThat(frequencies.all()).isEmpty();
    }

    @Test
    void theLandPageHasTheOwnFrequenciesAndTheAdminAllOfThem() {
        HubView hub = open(owner);
        click(owner, hub, "frequency-new", "Ores");
        String id = frequencies.all().getFirst().id();
        click(owner, hub, id, null);
        click(owner, hub, "frequency-public:" + id, "true");
        click(owner, hub, "frequency-rename:" + id, "Metals");
        assertThat(frequencies.find(id))
                .hasValueSatisfying(
                        one -> assertThat(one.isPublic() + " " + one.name()).isEqualTo("true Metals"));

        assertThat(ids(open(admin))).contains("all-frequencies");
        frequencies.setPublic(id, false);
        assertThat(ids(open(stranger))).doesNotContain("all-frequencies", "frequencies");

        HubView again = open(owner);
        click(owner, again, id, null);
        click(owner, again, "frequency-delete:" + id, null);
        click(owner, again, "frequency-delete:" + id, null);
        assertThat(frequencies.all()).isEmpty();
    }

    @Test
    void anOrdinaryPlayerSeesOthersPublicOnesOnThePageAndCannotChangeThem() {
        Frequency ores = make("Ores", false);
        Frequency gate = make("Gate", true);
        HubView hub = open(stranger);

        assertThat(ids(hub)).contains("public-frequencies").doesNotContain("all-frequencies", "frequencies");
        assertThat(cards(hub)).containsExactly(gate.id());
        click(stranger, hub, gate.id(), null);
        assertThat(ids(hub))
                .contains("frequency-owner:" + gate.id())
                .doesNotContain(
                        "frequency-rename:" + gate.id(),
                        "frequency-public:" + gate.id(),
                        "frequency-delete:" + gate.id());

        click(stranger, hub, "frequency-rename:" + gate.id(), "Mine");
        click(stranger, hub, "frequency-public:" + gate.id(), "false");
        click(stranger, hub, "frequency-delete:" + gate.id(), null);
        click(stranger, hub, "frequency-delete:" + gate.id(), null);

        assertThat(frequencies.all()).containsExactlyInAnyOrder(ores, gate);
        assertThat(ids(open(owner))).doesNotContain("public-frequencies");
        assertThat(ids(open(admin))).contains("all-frequencies").doesNotContain("public-frequencies");
    }

    private Frequency make(String name, boolean open) {
        Result<Frequency> made = frequencies.create(owner.id(), name, open);
        ok(made);
        return made.value();
    }

    private FakePlatform restart() {
        runtime.shutdown();
        FakePlatform again = new FakePlatform();
        again.frequencyFile = platform.frequencyFile;
        again.lockedFiles.addAll(platform.lockedFiles);
        next = new ModRuntime(again, RuntimeTestBase.class.getClassLoader());
        next.setup();
        next.start();
        frequencies = ControlCoreApi.get().frequencies();
        return again;
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(), List.of("admin", "settings", "announcements", "backups", "bans", "players", "restart"));
        return player;
    }

    private String run(String command, PlayerInfo player) {
        return run(command, player, Map.of());
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        var result = platform.commands.run(command, player, args);
        return result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands
                        .run("cc-hub", player, Map.of("page", "controlcore:land"))
                        .isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static void click(PlayerInfo player, HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        ChangeContext.fromPanel(
                player.id(),
                player.name(),
                () -> hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                        .orElseThrow());
    }

    private static List<String> ids(HubView hub) {
        return hub.current().elements().stream().map(HubElement::id).toList();
    }

    private static List<String> cards(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.CardGrid.class::isInstance)
                .flatMap(grid -> ((HubElement.CardGrid) grid).cards().stream())
                .map(HubElement.Card::id)
                .toList();
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess())
                .as(() -> result.isFailure() ? result.error().code() : "ok")
                .isTrue();
    }

    private static String code(Result<?> result) {
        return result.isFailure() ? result.error().code() : "ok";
    }
}
