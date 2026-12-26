package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ModerationApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.model.players.PlayerAction;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import org.junit.jupiter.api.Test;

/** Staff notes and "Forget player" (decision 11, CC-153): one new save file, a right of its own, a delete path. */
class ModerationNotesRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo ana;
    private PlayerInfo mia;

    private void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ana = platform.players.join("Ana");
        mia = platform.players.join("Mia");
    }

    private void miaIsStaffWith(String... denied) {
        platform.deniedNodesFor.put(
                mia.id(),
                java.util.stream.Stream.concat(
                                java.util.stream.Stream.of("settings", "admin"), java.util.stream.Stream.of(denied))
                        .toList());
    }

    private String run(PlayerInfo who, String command, Map<String, Object> arguments) {
        return platform.commands
                .run(command, who, arguments)
                .fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private String confirmedForget(PlayerInfo who, String player) {
        return run(who, "cc-forget", Map.of("player", player, "confirm", "confirm"));
    }

    @Test
    void theCommandSaysWhatToTypeBeforeItDeletes() {
        start();
        note(admin, "Ana", "text");

        String shown = platform.commands
                .run("cc-forget", admin, Map.of("player", "Ana"))
                .fold(
                        reply -> "",
                        error -> net.ofatech.controlcore.fakes.TestTexts.english()
                                .translate(error.message()));

        assertThat(shown)
                .contains("can't be undone", "may still hold", "--confirm=confirm")
                .doesNotContain("{", "Press again");
        assertThat(platform.moderation.data.notes()).hasSize(1);
    }

    @Test
    void theConsoleMustTypeConfirmToo() {
        start();
        note(admin, "Ana", "text");
        String id = ana.id().value().toString();

        String shown = platform.commands
                .runAsConsole("cc-forget", Map.of("player", id))
                .fold(
                        reply -> "",
                        error -> net.ofatech.controlcore.fakes.TestTexts.english()
                                .translate(error.message()));

        assertThat(shown).contains("--confirm=confirm", "may still hold");
        assertThat(platform.moderation.data.notes()).hasSize(1);

        assertThat(platform.commands
                        .runAsConsole("cc-forget", Map.of("player", id, "confirm", "confirm"))
                        .isSuccess())
                .isTrue();
        assertThat(platform.moderation.data.notes()).isEmpty();
    }

    private String note(PlayerInfo who, String player, String text) {
        return run(who, "cc-note", Map.of("player", player, "text", text));
    }

    private PlayersView viewOf(PlayerInfo who) {
        platform.commands.run("cc-hub", who, Map.of());
        return platform.controlPanel.lastContent.players().orElseThrow();
    }

    @Test
    void anAdminWritesAndReadsNotesThroughTheCommandsAndTheApi() {
        start();

        assertThat(note(admin, "Ana", "burned the farm twice")).doesNotStartWith("refused");

        assertThat(run(admin, "cc-notes", Map.of("player", "Ana"))).contains("burned the farm twice");
        ModerationApi.Note found = ControlCoreApi.get()
                .moderation()
                .actingFor(admin.id())
                .notes(ana.id())
                .value()
                .getFirst();
        assertThat(found.text()).isEqualTo("burned the farm twice");
        assertThat(found.staff()).contains(admin.id());
        assertThat(platform.moderation.data.notes()).hasSize(1);
        assertThat(platform.moderation.data.notes().getFirst().player()).isEqualTo(ana.id());
    }

    @Test
    void staffWithoutTheNotesRightCannotWriteOrReadNotesAndTheDetailsPageHidesThem() {
        start();
        note(admin, "Ana", "secret about Ana");
        miaIsStaffWith("players.notes");

        assertThat(note(mia, "Ana", "mine")).isEqualTo("refused: Moderation.Forbidden");
        assertThat(run(mia, "cc-notes", Map.of("player", "Ana"))).isEqualTo("refused: Moderation.Forbidden");
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(mia.id())
                        .notes(ana.id())
                        .isFailure())
                .isTrue();
        assertThat(details(mia)).doesNotContain("secret about Ana");
        assertThat(details(admin)).contains("secret about Ana");
    }

    private String details(PlayerInfo who) {
        return viewOf(who).details(ana.id().value().toString()).join().value().lines().stream()
                .map(PlayersView.Line::text)
                .reduce("", (left, right) -> left + "\n" + right);
    }

    @Test
    void aStaffMemberWithOnlyTheNotesRightMayWriteAndRead() {
        start();
        miaIsStaffWith();

        assertThat(note(mia, "Ana", "polite after a talk")).doesNotStartWith("refused");
        assertThat(run(mia, "cc-notes", Map.of("player", "Ana"))).contains("polite after a talk");
        assertThat(platform.moderation.data.notes().getFirst().staff()).contains(mia.id());
    }

    @Test
    void aNoteIsOneToFiveHundredCharactersAndAFileThatCannotBeWrittenRefusesIt() {
        start();

        assertThat(note(admin, "Ana", "  ")).isEqualTo("refused: Moderation.BadText");
        assertThat(note(admin, "Ana", "x".repeat(501))).isEqualTo("refused: Moderation.BadText");
        assertThat(note(admin, "Ana", "x".repeat(500))).doesNotStartWith("refused");

        platform.moderation.writable = false;
        assertThat(note(admin, "Ana", "second")).isEqualTo("refused: Moderation.NotSaved");
        assertThat(platform.moderation.data.notes()).hasSize(1);
        assertThat(run(admin, "cc-notes", Map.of("player", "Ana"))).doesNotContain("second");
    }

    @Test
    void forgetDeletesEveryNoteOfThePlayerOnlyAndWritesOneHistoryLineWithoutContent() {
        start();
        note(admin, "Ana", "text about Ana");
        note(admin, "Mia", "text about Mia");
        int before = platform.changeLog.records.size();

        String answer = confirmedForget(admin, ana.id().value().toString());

        assertThat(answer).doesNotStartWith("refused");
        assertThat(platform.moderation.data.notes())
                .extracting(StaffNote::player)
                .containsExactly(mia.id());
        assertThat(platform.changeLog.records.subList(before, platform.changeLog.records.size()))
                .hasSize(1)
                .allSatisfy(record -> {
                    assertThat(record.target()).startsWith("player:forget:");
                    assertThat(record.oldValue()).isEmpty();
                    assertThat(record.newValue()).isEqualTo("erased");
                });
    }

    @Test
    void bothForgetPathsSayThatBackupsStillHoldTheRecords() {
        start();
        note(admin, "Ana", "text about Ana");
        note(admin, "Mia", "text about Mia");

        String byCommand = confirmedForget(admin, ana.id().value().toString());
        assertThat(byCommand).doesNotStartWith("refused");
        assertThat(byCommand)
                .contains("Backups made by ControlCore or by the owner may still hold the records, "
                        + "and restoring one brings them back.");

        String byScreen =
                viewOf(admin).forget(mia.id().value().toString()).join().value();
        assertThat(byScreen)
                .contains("Backups made by ControlCore or by the owner may still hold the records, "
                        + "and restoring one brings them back.");

        assertThat(run(admin, "cc-forget", Map.of("player", ana.id().value().toString())))
                .isEqualTo("refused: Moderation.Confirm");
        assertThat(platform.moderation.data.notes()).isEmpty();
        assertThat(confirmedForget(admin, ana.id().value().toString())).contains("may still hold");
        assertThat(platform.moderation.data.notes()).isEmpty();
    }

    @Test
    void forgettingAPlayerWithNothingKeptStillLeavesTheHistoryLineThatItWasDone() {
        start();
        int before = platform.changeLog.records.size();

        var forgotten = ControlCoreApi.get().moderation().forget(ana.id());

        assertThat(forgotten.value()).isZero();
        assertThat(platform.changeLog.records.size()).isEqualTo(before + 1);
    }

    @Test
    void onlyAnAdminMayForgetAPlayerAndTheNotesRightIsNotEnough() {
        start();
        note(admin, "Ana", "text about Ana");
        miaIsStaffWith();

        assertThat(confirmedForget(mia, ana.id().value().toString())).isEqualTo("refused: Moderation.Forbidden");
        assertThat(platform.moderation.data.notes()).hasSize(1);
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(mia.id())
                        .forget(ana.id())
                        .isFailure())
                .isTrue();
        assertThat(ControlCoreApi.get()
                        .moderation()
                        .actingFor(admin.id())
                        .forget(ana.id())
                        .isSuccess())
                .isTrue();
    }

    @Test
    void theHistoryLineOfANoteHasNoText() {
        start();
        int before = platform.changeLog.records.size();

        note(admin, "Ana", "very private words");

        assertThat(platform.changeLog.records.subList(before, platform.changeLog.records.size()))
                .hasSize(1)
                .allSatisfy(record -> {
                    assertThat(record.target()).startsWith("player:note:");
                    assertThat(record.oldValue() + record.newValue()).doesNotContain("private");
                });
    }

    @Test
    void notesOfAPlayerNotSeenFor365DaysAreErasedTheNextTimeTheFileIsSaved() {
        PlayerId old = PlayerId.of(java.util.UUID.randomUUID());
        PlayerId recent = PlayerId.of(java.util.UUID.randomUUID());
        platform.moderation.data = new ModerationData(List.of(
                new StaffNote(
                        "n-old",
                        platform.clock.now.minus(Duration.ofDays(500)),
                        old,
                        java.util.Optional.empty(),
                        "old"),
                new StaffNote(
                        "n-new",
                        platform.clock.now.minus(Duration.ofDays(20)),
                        recent,
                        java.util.Optional.empty(),
                        "new")));
        start();
        platform.playerData.put(
                old,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(400)).toString());
        platform.playerData.put(
                recent,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(10)).toString());

        note(admin, "Ana", "trigger a save");

        assertThat(platform.moderation.data.notes())
                .extracting(StaffNote::text)
                .containsExactlyInAnyOrder("new", "trigger a save");
    }

    @Test
    void forgetFailsAndWritesNoHistoryLineWhileTheFileCannotBeUsed() {
        start();
        platform.moderation.usable = false;
        int before = platform.changeLog.records.size();

        var forgotten = ControlCoreApi.get().moderation().forget(ana.id());

        assertThat(forgotten.isFailure()).isTrue();
        assertThat(forgotten.error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(confirmedForget(admin, ana.id().value().toString())).isEqualTo("refused: Moderation.NotSaved");
        assertThat(platform.changeLog.records).hasSize(before);
    }

    @Test
    void forgetFailsWhenAnExpiredNoteOfThePlayerCannotBeRemovedFromTheFile() {
        PlayerId gone = PlayerId.of(java.util.UUID.randomUUID());
        platform.moderation.data = new ModerationData(List.of(new StaffNote(
                "n-expired",
                platform.clock.now.minus(Duration.ofDays(500)),
                gone,
                java.util.Optional.empty(),
                "still on disk")));
        start();
        platform.playerData.put(
                gone,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(400)).toString());
        platform.moderation.writable = false;
        int before = platform.changeLog.records.size();

        var forgotten = ControlCoreApi.get().moderation().forget(gone);

        assertThat(forgotten.isFailure()).isTrue();
        assertThat(forgotten.error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(platform.moderation.data.notes()).hasSize(1);
        assertThat(platform.changeLog.records).hasSize(before);

        platform.moderation.writable = true;
        assertThat(ControlCoreApi.get().moderation().forget(gone).value()).isEqualTo(1);
        assertThat(platform.moderation.data.notes()).isEmpty();
    }

    @Test
    void forgetFailsAndWritesNoHistoryLineWhenACopyOfTheFileCannotBeCleared() {
        start();
        note(admin, "Ana", "text about Ana");
        platform.moderation.copiesStuck = true;
        int before = platform.changeLog.records.size();

        var forgotten = ControlCoreApi.get().moderation().forget(ana.id());

        assertThat(forgotten.isFailure()).isTrue();
        assertThat(forgotten.error().code()).isEqualTo("Moderation.NotSaved");
        assertThat(platform.changeLog.records).hasSize(before);

        platform.moderation.copiesStuck = false;
        assertThat(ControlCoreApi.get().moderation().forget(ana.id()).isSuccess())
                .isTrue();
        assertThat(platform.moderation.erasedCopiesOf).containsExactly(ana.id());
    }

    @Test
    void forgetOfAPlayerWithNothingInMemoryStillRewritesTheFile() {
        start();
        platform.moderation.writable = false;

        var forgotten = ControlCoreApi.get().moderation().forget(ana.id());

        assertThat(forgotten.isFailure()).isTrue();
        assertThat(forgotten.error().code()).isEqualTo("Moderation.NotSaved");
    }

    @Test
    void anExpiryWhoseCopiesCouldNotBeClearedIsTriedAgain() {
        PlayerId old = PlayerId.of(java.util.UUID.randomUUID());
        platform.moderation.data = new ModerationData(List.of(new StaffNote(
                "n-old", platform.clock.now.minus(Duration.ofDays(500)), old, java.util.Optional.empty(), "old")));
        start();
        platform.playerData.put(
                old,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(400)).toString());
        platform.moderation.copiesStuck = true;
        note(admin, "Ana", "a save while the copy is stuck");
        platform.moderation.copiesStuck = false;

        ControlCoreApi.get().moderation().notes(ana.id());

        assertThat(platform.moderation.erasedCopiesOf).containsExactly(old);
    }

    @Test
    void aFileThatCouldNotBeReadSaysSoInsteadOfNoNotes() {
        start();
        note(admin, "Ana", "kept in a file that later cannot be read");
        platform.moderation.readable = false;

        var read = ControlCoreApi.get().moderation().notes(ana.id());

        assertThat(read.isFailure()).isTrue();
        assertThat(read.error().code()).isEqualTo("Moderation.NotRead");
        assertThat(run(admin, "cc-notes", Map.of("player", "Ana"))).isEqualTo("refused: Moderation.NotRead");
        assertThat(details(admin))
                .as("the details say the notes could not be read, they do not look empty")
                .contains("could not be read");
    }

    @Test
    void aNoteOnAPlayerLastSeenOverAYearAgoIsKeptForAYearFromTheNote() {
        start();
        PlayerId away = PlayerId.of(java.util.UUID.randomUUID());
        platform.playerData.put(
                away,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(400)).toString());

        assertThat(ControlCoreApi.get().moderation().note(away, "written today").isSuccess())
                .isTrue();
        note(admin, "Mia", "another save");

        assertThat(ControlCoreApi.get().moderation().notes(away).value())
                .extracting(ModerationApi.Note::text)
                .containsExactly("written today");

        platform.clock.now = platform.clock.now.plus(Duration.ofDays(364));
        note(admin, "Mia", "save after 364 days");
        assertThat(ControlCoreApi.get().moderation().notes(away).value()).hasSize(1);

        platform.clock.now = platform.clock.now.plus(Duration.ofDays(2));
        note(admin, "Mia", "save after 366 days");
        assertThat(ControlCoreApi.get().moderation().notes(away).value()).isEmpty();
    }

    @Test
    void anOldNoteOnAPlayerWhoJoinedRecentlyIsKeptBecauseTheYearCountsFromTheLaterOfTheTwo() {
        PlayerId back = PlayerId.of(java.util.UUID.randomUUID());
        platform.moderation.data = new ModerationData(List.of(new StaffNote(
                "n-old-note",
                platform.clock.now.minus(Duration.ofDays(500)),
                back,
                java.util.Optional.empty(),
                "written long ago")));
        start();
        platform.playerData.put(
                back,
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(10)).toString());

        note(admin, "Ana", "trigger a save");

        assertThat(platform.moderation.data.notes())
                .extracting(StaffNote::text)
                .containsExactlyInAnyOrder("written long ago", "trigger a save");
    }

    @Test
    void notesOfAPlayerWhoIsOnlineAreKeptEvenIfTheirLastSeenIsOld() {
        start();
        platform.moderation.data = new ModerationData(List.of(new StaffNote(
                "n-online",
                platform.clock.now.minus(Duration.ofDays(500)),
                ana.id(),
                java.util.Optional.empty(),
                "about the online player")));
        platform.playerData.put(
                ana.id(),
                "session.last-seen",
                platform.clock.now.minus(Duration.ofDays(400)).toString());

        note(admin, "Mia", "trigger a save");

        assertThat(platform.moderation.data.notes())
                .extracting(StaffNote::text)
                .containsExactlyInAnyOrder("about the online player", "trigger a save");
    }

    @Test
    void theNotesOfOnePlayerAreNeverShownForAnother() {
        start();
        note(admin, "Ana", "only about Ana");
        note(admin, "Mia", "only about Mia");

        assertThat(run(admin, "cc-notes", Map.of("player", "Ana")))
                .contains("only about Ana")
                .doesNotContain("only about Mia");
        assertThat(ControlCoreApi.get().moderation().notes(mia.id()).value())
                .extracting(ModerationApi.Note::text)
                .containsExactly("only about Mia");
        assertThat(details(admin)).contains("only about Ana").doesNotContain("only about Mia");
    }

    @Test
    void aNoteOrAnErasingCannotBeUndoneFromHistoryAndSaysWhy() {
        start();
        note(admin, "Ana", "kept");
        long noteLine = platform.changeLog.records.getLast().id();
        assertThat(run(admin, "cc-forget", Map.of("player", mia.id().value().toString())))
                .isEqualTo("refused: Moderation.Confirm");
        confirmedForget(admin, mia.id().value().toString());
        long forgetLine = platform.changeLog.records.getLast().id();

        for (long id : new long[] {noteLine, forgetLine}) {
            var undone = ControlCoreApi.get().history().rollback(id);
            assertThat(undone.isFailure()).isTrue();
            assertThat(undone.error().code()).isEqualTo("Players.NoteUndo");
        }
        assertThat(platform.moderation.data.notes()).hasSize(1);
    }

    @Test
    void theNoteAndForgetActionsAreOnThePlayersScreenForThoseWhoMayUseThem() {
        start();
        PlayersView adminView = viewOf(admin);
        assertThat(PlayerAction.allowedBy(adminView.rights())).contains(PlayerAction.NOTE_ADD, PlayerAction.FORGET);

        assertThat(adminView
                        .apply(PlayerAction.NOTE_ADD, new PlayerAction.Input("Ana", "", "from the form", "", ""))
                        .join()
                        .isSuccess())
                .isTrue();
        assertThat(platform.moderation.data.notes().getFirst().text()).isEqualTo("from the form");

        miaIsStaffWith("players.notes");
        assertThat(PlayerAction.allowedBy(viewOf(mia).rights()))
                .doesNotContain(PlayerAction.NOTE_ADD, PlayerAction.FORGET);

        miaIsStaffWith();
        assertThat(PlayerAction.allowedBy(viewOf(mia).rights()))
                .contains(PlayerAction.NOTE_ADD)
                .doesNotContain(PlayerAction.FORGET);

        assertThat(adminView
                        .apply(PlayerAction.FORGET, new PlayerAction.Input("Ana", "", "", "", ""))
                        .join()
                        .isSuccess())
                .isTrue();
        assertThat(platform.moderation.data.notes()).isEmpty();
    }
}
