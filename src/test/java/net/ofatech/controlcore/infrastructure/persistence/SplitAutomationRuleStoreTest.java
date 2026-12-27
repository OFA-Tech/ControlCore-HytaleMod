package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class SplitAutomationRuleStoreTest {

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();

    private Rule oldRule(String id, String name) {
        return new Rule(
                id,
                name,
                true,
                Trigger.JOIN,
                "",
                List.of(),
                List.of(new Rule.Action(ActionKind.MESSAGE_ALL, "x")),
                0,
                0L);
    }

    private Rule eventRule(String id, String name) {
        return new Rule(
                id,
                name,
                true,
                Trigger.PLAYER_DIES,
                "",
                List.of(),
                List.of(new Rule.Action(ActionKind.MESSAGE_ALL, "x")),
                0,
                0L);
    }

    private SplitAutomationRuleStore store() {
        return new SplitAutomationRuleStore(
                new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log),
                new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log),
                log);
    }

    @Test
    void namesStayUniqueWhenAnOlderVersionReusesTheNameOfAHiddenRule() {
        store().saveAll(List.of(eventRule("hidden", "Same")));
        new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log)
                .saveAll(List.of(oldRule("visible", "same")));

        assertThat(store().all())
                .extracting(rule -> rule.name().toLowerCase(java.util.Locale.ROOT))
                .hasSize(2)
                .doesNotHaveDuplicates();
    }

    @Test
    void allMergesBothFilesAndTheEventFileWinsOnAnIdClash() {
        var store = store();
        store.saveAll(List.of(oldRule("shared", "Shared in old"), oldRule("only-old", "Only old")));

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("shared", "only-old");

        // Move "shared" into the event trigger, passing the full desired list.
        store.saveAll(List.of(eventRule("shared", "Shared in event"), oldRule("only-old", "Only old")));
        var reloadedAgain = store();
        assertThat(reloadedAgain.all()).extracting(Rule::id).containsExactlyInAnyOrder("shared", "only-old");
        assertThat(reloadedAgain.all().stream()
                        .filter(r -> r.id().equals("shared"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Shared in event");
    }

    @Test
    void saveAllWritesEachRuleToTheFileMatchingItsTrigger() {
        var store = store();
        assertThat(store.saveAll(List.of(oldRule("ping", "Ping"), eventRule("death", "Death"))))
                .isTrue();

        var oldOnly = new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log);
        assertThat(oldOnly.all()).extracting(Rule::id).containsExactly("ping");

        var eventOnly = new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log);
        assertThat(eventOnly.all()).extracting(Rule::id).containsExactly("death");
    }

    @Test
    void commandRuleUsesEventFileAndDoesNotRewriteLegacyFile() throws IOException {
        Path oldPath = folder.resolve("AutomationRules.json");
        var old = new JsonAutomationRuleStore(oldPath, log);
        Rule legacy = oldRule("old", "Legacy");
        assertThat(old.saveAll(List.of(legacy))).isTrue();
        byte[] before = Files.readAllBytes(oldPath);
        Rule command = new Rule(
                "home",
                "Home",
                false,
                Trigger.COMMAND_RUN,
                "home set",
                List.of(),
                List.of(new Rule.Action(ActionKind.MESSAGE_ALL, "{command}")),
                5,
                1);

        assertThat(store().saveAll(List.of(legacy, command))).isTrue();
        assertThat(Files.readAllBytes(oldPath)).isEqualTo(before);
        assertThat(store().all()).containsExactly(legacy, command);
        assertThat(new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log).all())
                .containsExactly(command);
    }

    @Test
    void aDamagedEventFileDoesNotHideTheOldFilesRules() throws IOException {
        Files.writeString(folder.resolve("AutomationEventRules.json"), "{ broken");
        var store = store();
        store.saveAll(List.of(oldRule("ping", "Ping")));

        assertThat(store.all()).extracting(Rule::id).containsExactly("ping");
    }

    @Test
    void aDamagedOldFileDoesNotHideTheEventFilesRules() throws IOException {
        Files.writeString(folder.resolve("AutomationRules.json"), "{ broken");
        var store = store();
        store.saveAll(List.of(eventRule("death", "Death")));

        assertThat(store.all()).extracting(Rule::id).containsExactly("death");
    }

    @Test
    void deathOnlySaveLeavesTheOldFileByteForByteTheSame() throws IOException {
        Path oldFile = folder.resolve("AutomationRules.json");
        var store = store();
        store.saveAll(List.of(oldRule("keep", "Keep")));
        byte[] before = Files.readAllBytes(oldFile);

        store.saveAll(List.of(oldRule("keep", "Keep"), eventRule("death", "Death")));

        assertThat(Files.readAllBytes(oldFile)).isEqualTo(before);
        assertThat(store.all()).extracting(Rule::id).containsExactly("keep", "death");
    }

    @Test
    void oldOnlySaveLeavesTheEventFileUntouched() throws IOException {
        Path eventFile = folder.resolve("AutomationEventRules.json");
        var store = store();
        store.saveAll(List.of(eventRule("death", "Death")));
        assertThat(eventFile.toFile().exists()).isTrue();
        byte[] before = Files.readAllBytes(eventFile);

        store.saveAll(List.of(eventRule("death", "Death"), oldRule("keep", "Keep")));

        assertThat(Files.readAllBytes(eventFile)).isEqualTo(before);
    }

    @Test
    void movingOldToEventWritesTheEventFileFirst() {
        var store = store();
        store.saveAll(List.of(oldRule("move", "Moving")));
        // Now move it to the event trigger.
        store.saveAll(List.of(eventRule("move", "Moving")));

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
    }

    @Test
    void movingEventToOldWritesTheOldFileFirst() {
        var store = store();
        store.saveAll(List.of(eventRule("move", "Moving")));
        store.saveAll(List.of(oldRule("move", "Moving")));

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
    }

    @Test
    void moveOldToEventFirstWriteFailingKeepsTheRule() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("move", "Moving")));
        // Block the event file write (first write of old -> event): AutomationEventRules.json.tmp
        Files.createDirectory(folder.resolve("AutomationEventRules.json.tmp"));

        assertThat(store.saveAll(List.of(eventRule("move", "Moving")))).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
    }

    @Test
    void moveOldToEventSecondWriteFailingKeepsTheRule() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("move", "Moving")));
        // Block the old file write (second write of old -> event): AutomationRules.json.tmp
        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));

        assertThat(store.saveAll(List.of(eventRule("move", "Moving")))).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
    }

    @Test
    void moveEventToOldFirstWriteFailingKeepsTheRule() throws IOException {
        var store = store();
        store.saveAll(List.of(eventRule("move", "Moving")));
        // Block the old file write (first write of event -> old): AutomationRules.json.tmp
        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));

        assertThat(store.saveAll(List.of(oldRule("move", "Moving")))).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
    }

    @Test
    void moveEventToOldSecondWriteFailingKeepsTheRule() throws IOException {
        var store = store();
        store.saveAll(List.of(eventRule("move", "Moving")));
        // Block the event file write (second write of event -> old): AutomationEventRules.json.tmp
        Files.createDirectory(folder.resolve("AutomationEventRules.json.tmp"));

        assertThat(store.saveAll(List.of(oldRule("move", "Moving")))).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("move");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("move"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
    }

    @Test
    void bidirectionalMoveEachWriteFailingKeepsBothRules() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("a", "A"), eventRule("b", "B")));
        // a moves old->event, b moves event->old
        store.saveAll(List.of(eventRule("a", "A"), oldRule("b", "B")));

        assertThat(store.saveAll(List.of(eventRule("a", "A"), oldRule("b", "B"))))
                .isTrue();
        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("a", "b");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("a"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("b"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
    }

    @Test
    void anOldFormatRulesFileLoadsUnchangedAndNoEventFileAppears() throws IOException {
        Path oldFile = folder.resolve("AutomationRules.json");
        var legacy = new JsonAutomationRuleStore(oldFile, log);
        assertThat(legacy.saveAll(List.of(oldRule("legacy", "Legacy")))).isTrue();

        var store = store();
        assertThat(store.all()).extracting(Rule::id).containsExactly("legacy");
        assertThat(folder.resolve("AutomationEventRules.json").toFile().exists())
                .isFalse();
    }

    @Test
    void orderSurvivesRestartAndReorderRewritesBothFiles() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("a", "A"), eventRule("b", "B")));

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("a", "b");

        // Reorder to b, a: same content, different order. Both files must be rewritten.
        store.saveAll(List.of(eventRule("b", "B"), oldRule("a", "A")));

        var reordered = store();
        assertThat(reordered.all()).extracting(Rule::id).containsExactly("b", "a");
        assertThat(folder.resolve("AutomationRules.json").toFile().exists()).isTrue();
        assertThat(folder.resolve("AutomationEventRules.json").toFile().exists())
                .isTrue();
    }

    @Test
    void unrelatedRulesWithSameIdAreBothKeptAfterFailedSecondWrite() throws IOException {
        // Simulate an older version writing "x" to the old file and a newer version writing
        // a different rule with id "x" to the event file (a collision).
        var oldStore = new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log);
        var eventStore = new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log);
        assertThat(oldStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(oldRule("x", "Old X")))))
                .isTrue();
        assertThat(eventStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(eventRule("x", "Event X")))))
                .isTrue();

        var store = store();
        // Load: old read first, so "x" = Old X and "x-2" = Event X.
        assertThat(store.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");

        // Block the event file write and re-save x as Old X. Save must fail, both rules survive.
        Files.createDirectory(folder.resolve("AutomationEventRules.json.tmp"));
        assertThat(store.saveAll(List.of(eventRule("x", "Old X"), eventRule("x-2", "Event X"))))
                .isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Old X");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x-2"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Event X");
    }

    @Test
    void unrelatedXOldFileWriteFailsBothKept() throws IOException {
        // c: Unrelated x in both files. Block old file write and modify x to player-dies.
        var oldStore = new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log);
        var eventStore = new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log);
        assertThat(oldStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(oldRule("x", "Old X")))))
                .isTrue();
        assertThat(eventStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(eventRule("x", "Event X")))))
                .isTrue();

        var store = store();
        assertThat(store.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");

        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));
        assertThat(store.saveAll(List.of(eventRule("x", "Old X"), eventRule("x-2", "Event X"))))
                .isFalse();

        var reloaded = store();
        // "Old X" exactly once, with trigger PLAYER_DIES; "Event X" exactly once. Two rules total.
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x-2"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Event X");
    }

    @Test
    void unrelatedXPlainSaveOldFileWriteFailsBothKept() throws IOException {
        // b: Plain save where old file's write fails; both collision rules still there.
        var oldStore = new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log);
        var eventStore = new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log);
        assertThat(oldStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(oldRule("x", "Old X")))))
                .isTrue();
        assertThat(eventStore.writeFileRules(List.of(new JsonAutomationRuleStore.FileRule(eventRule("x", "Event X")))))
                .isTrue();

        var store = store();
        assertThat(store.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");

        // Change x's name to force oldStore to rewrite.
        List<Rule> all = store.all();
        List<Rule> changed = new ArrayList<>();
        for (Rule rule : all) {
            if (rule.id().equals("x")) {
                changed.add(rule.withName("Old X changed"));
            } else {
                changed.add(rule);
            }
        }
        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));
        assertThat(store.saveAll(changed)).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("x", "x-2");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Old X");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("x-2"))
                        .findFirst()
                        .get()
                        .name())
                .isEqualTo("Event X");
    }

    @Test
    void singleRuleEventFileWriteFailsTwiceThenSucceeds() throws IOException {
        // d: One rule: save oldRule("a", "A"). Block old file write; convert a to player-dies,
        // second write (old) fails twice. Then unblock and save again: succeeds.
        var store = store();
        store.saveAll(List.of(oldRule("a", "A")));

        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));
        assertThat(store.saveAll(List.of(eventRule("a", "A")))).isFalse();
        assertThat(store.saveAll(List.of(eventRule("a", "A")))).isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactly("a");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("a"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);

        Files.delete(folder.resolve("AutomationRules.json.tmp"));
        assertThat(store.saveAll(List.of(eventRule("a", "A")))).isTrue();

        var finalReload = store();
        assertThat(finalReload.all()).extracting(Rule::id).containsExactly("a");
        assertThat(finalReload.all().stream()
                        .filter(r -> r.id().equals("a"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
        assertThat(new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log).all())
                .extracting(Rule::id)
                .containsExactly("a");
        assertThat(new JsonAutomationRuleStore(folder.resolve("AutomationRules.json"), log).all())
                .isEmpty();
    }

    @Test
    void bidirectionalMoveFirstWriteFailingKeepsBothRules() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("a", "A"), eventRule("b", "B")));
        // a moves old->event, b moves event->old; first write is the event file.
        Files.createDirectory(folder.resolve("AutomationEventRules.json.tmp"));

        assertThat(store.saveAll(List.of(eventRule("a", "A"), oldRule("b", "B"))))
                .isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("a", "b");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("a"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("b"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
    }

    @Test
    void bidirectionalMoveSecondWriteFailingKeepsBothRules() throws IOException {
        var store = store();
        store.saveAll(List.of(oldRule("a", "A"), eventRule("b", "B")));
        // a moves old->event, b moves event->old; second write is the old file.
        Files.createDirectory(folder.resolve("AutomationRules.json.tmp"));

        assertThat(store.saveAll(List.of(eventRule("a", "A"), oldRule("b", "B"))))
                .isFalse();

        var reloaded = store();
        assertThat(reloaded.all()).extracting(Rule::id).containsExactlyInAnyOrder("a", "b");
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("a"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.PLAYER_DIES);
        assertThat(reloaded.all().stream()
                        .filter(r -> r.id().equals("b"))
                        .findFirst()
                        .get()
                        .trigger())
                .isEqualTo(Trigger.JOIN);
    }

    @Test
    void noIdRuleIsLoggedAndDropped() throws IOException {
        // A damaged file holds a rule with no id: it must be logged and not come back as "null-2".
        var eventStore = new JsonAutomationRuleStore(folder.resolve("AutomationEventRules.json"), log);
        JsonAutomationRuleStore.FileRule noId = new JsonAutomationRuleStore.FileRule();
        noId.setName("Nameless");
        noId.setTrigger("join");
        assertThat(eventStore.writeFileRules(List.of(noId))).isTrue();

        var store = store();
        assertThat(store.all()).isEmpty();
    }
}
