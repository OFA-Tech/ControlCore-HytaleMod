package net.ofatech.controlcore.application.saves;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.Save.State;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.persistence.PlayerDataService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles;
import net.ofatech.controlcore.infrastructure.persistence.GsonSaveText;
import net.ofatech.controlcore.infrastructure.persistence.JsonPlayerDataStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class PlayerSaveTest {

    private static final SaveFormat V2 =
            SaveFormat.version(2).upgrade(0, old -> "[\"" + old + "\"]").upgrade(1, old -> "{\"list\":" + old + "}");

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();
    private final PlayerData data = new FakePlayerData();
    private final PlayerDataService values = new PlayerDataService(data, log);
    private final PlayerId player = PlayerId.of(UUID.randomUUID());

    @Test
    void anOldValueIsUpgradedAndItsCopyStaysOutOfTheModsKeys() {
        values.put(player, "helixcore", "traits", "strong");

        Save save = saves(data).player(player, "helixcore", "traits", V2);

        assertThat(save.read()).contains("{\"list\":[\"strong\"]}");
        assertThat(save.state()).isEqualTo(State.UPGRADED);
        assertThat(values.keys(player, "helixcore")).containsExactly("traits");
        assertThat(data.all().get(player)).containsValue("strong");
        assertThat(saves(data).player(player, "helixcore", "traits", V2).state())
                .isEqualTo(State.CURRENT);
    }

    @Test
    void aSecondCopyOfOneVersionDoesNotReplaceTheFirst() {
        values.put(player, "helixcore", "traits", "first");
        saves(data).player(player, "helixcore", "traits", V2).read();
        values.put(player, "helixcore", "traits", "second");
        saves(data).player(player, "helixcore", "traits", V2).read();

        assertThat(data.all().get(player)).containsValues("first", "second");
    }

    @Test
    void aNewerValueIsNeverWrittenOver() {
        String original = "{\"saveVersion\":9,\"data\":{}}";
        values.put(player, "helixcore", "traits", original);

        Save save = saves(data).player(player, "helixcore", "traits", V2);

        assertThat(save.write("{}").error().code()).isEqualTo("Saves.Protected");
        assertThat(save.state()).isEqualTo(State.NEWER);
        assertThat(values.get(player, "helixcore", "traits")).contains(original);
    }

    @Test
    void aFailedUpgradeRunsAgainOnlyWhenTheValueChanged() {
        AtomicInteger runs = new AtomicInteger();
        SaveFormat format = SaveFormat.version(1).upgrade(0, old -> {
            runs.incrementAndGet();
            return old.equals("bad") ? "not json" : "{}";
        });
        values.put(player, "helixcore", "traits", "bad");
        Save save = saves(data).player(player, "helixcore", "traits", format);

        save.read();
        save.read();
        assertThat(runs).hasValue(1);
        assertThat(save.state()).isEqualTo(State.UPGRADE_FAILED);

        values.put(player, "helixcore", "traits", "good");
        assertThat(save.read()).contains("{}");
        assertThat(runs).hasValue(2);
    }

    @Test
    void aDamagedValueIsKeptAndTheSaveStartsEmpty() {
        values.put(player, "helixcore", "traits", "{\"a\":");

        Save save = saves(data).player(player, "helixcore", "traits", V2);

        assertThat(save.read()).isEmpty();
        assertThat(save.state()).isEqualTo(State.DAMAGED);
        assertThat(data.all().get(player)).containsValue("{\"a\":");
        assertThat(save.write("{}").isSuccess()).isTrue();
    }

    @Test
    void removingOneModsDataLeavesTheOthers() {
        values.put(player, "helixcore", "traits", "strong");
        values.put(player, "helixcore", "bonds", "{\"a\":");
        values.put(player, "helix", "traits", "weak");
        values.put(player, "helix", "bonds", "{\"b\":");
        values.put(player, "helix", "x:mod:helixcore:y", "tricky");
        data.put(player, "own", "kept");
        SavesService saves = saves(data);
        for (String mod : List.of("helixcore", "helix")) {
            saves.player(player, mod, "traits", V2).read();
            saves.player(player, mod, "bonds", V2).read();
        }
        saves.player(player, "helix", "x:mod:helixcore:y", V2).read();
        List<String> others = data.all().get(player).keySet().stream()
                .filter(key -> !key.contains("mod:helixcore:traits") && !key.contains("mod:helixcore:bonds"))
                .toList();

        values.removeAll("helixcore", player);

        assertThat(data.all().get(player).keySet()).containsExactlyInAnyOrderElementsOf(others);
        assertThat(others)
                .anyMatch(key -> key.startsWith("save-copy:"))
                .anyMatch(key -> key.startsWith("save-damaged:"));
    }

    @Test
    @SuppressWarnings("deprecation")
    void removingAPlayerErasesCopiesAndDamagedValuesToo() {
        values.put(player, "helixcore", "traits", "strong");
        values.put(player, "helixcore", "bonds", "{\"a\":");
        data.put(player, "own", "kept");
        SavesService saves = saves(data);
        saves.player(player, "helixcore", "traits", V2).read();
        saves.player(player, "helixcore", "bonds", V2).read();

        values.removeAll(player);

        assertThat(data.all().get(player)).containsOnlyKeys("own");
    }

    /** The saves ControlCore keeps for a player under its own id: the Guide's, the favourites and the waiting list. */
    private static final List<String> OWN_SAVES =
            List.of("guide-unlocks:acme", "guide-bookmarks", "guide-last", "favourites", "waiting");

    /** A save as it is on disk after an upgrade and after a damaged value: the live value, a copy and a damaged one. */
    private void saveWithCopyAndDamagedValue(String mod, String name) {
        data.put(player, PlayerDataService.stored(mod, name), "old");
        saves(data).player(player, mod, name, V2).read();
        data.put(player, PlayerDataService.stored(mod, name), "{\"a\":");
        Save damaged = saves(data).player(player, mod, name, V2);
        damaged.read();
        assertThat(damaged.write("{}").isSuccess()).isTrue();
    }

    private Map<String, String> controlCoresOwnValues() {
        OWN_SAVES.forEach(name -> saveWithCopyAndDamagedValue("controlcore", name));
        assertThat(data.all().get(player).keySet())
                .anyMatch(key -> key.startsWith("save-copy:") && key.contains("mod:controlcore:favourites"))
                .anyMatch(key -> key.startsWith("save-damaged:") && key.contains("mod:controlcore:waiting"));
        log.lines.clear();
        return Map.copyOf(data.all().get(player));
    }

    @Test
    @SuppressWarnings("deprecation")
    void removingAPlayerLeavesControlCoresOwnSavesWithTheirCopiesAndDamagedValues() {
        Map<String, String> own = controlCoresOwnValues();
        saveWithCopyAndDamagedValue("helixcore", "traits");
        data.put(player, "own", "kept");

        values.removeAll(player);

        Map<String, String> expected = new HashMap<>(own);
        expected.put("own", "kept");
        assertThat(data.all().get(player)).containsExactlyInAnyOrderEntriesOf(expected);
    }

    @Test
    void removingControlCoresOwnIdDoesNothing() {
        Map<String, String> own = controlCoresOwnValues();

        values.removeAll("controlcore", player);

        assertThat(data.all().get(player)).containsExactlyInAnyOrderEntriesOf(own);
        assertThat(log.lines)
                .filteredOn(line -> line.startsWith("WARN"))
                .singleElement()
                .asString()
                .contains("removeAll", "ControlCore's own");
    }

    @Test
    void aControlCoreIdWithSpacesIsTheSameIdAndDoesNothingEither() {
        Map<String, String> own = controlCoresOwnValues();

        values.removeAll("  controlcore ", player);

        assertThat(data.all().get(player)).containsExactlyInAnyOrderEntriesOf(own);
        assertThat(log.lines).filteredOn(line -> line.startsWith("WARN")).hasSize(1);
    }

    @Test
    void anIdThatOnlyDiffersInCaseIsAnotherModAndTouchesNothingOfControlCores() {
        Map<String, String> own = controlCoresOwnValues();
        saveWithCopyAndDamagedValue("ControlCore", "favourites");

        values.removeAll("ControlCore", player);

        assertThat(data.all().get(player)).containsExactlyInAnyOrderEntriesOf(own);
    }

    @Test
    void everythingIsProtectedWhenThePlayerFileCannotBeOpened() throws Exception {
        Path file = folder.resolve("players.json");
        Files.createDirectory(file);
        PlayerData locked = new JsonPlayerDataStore(file, log);

        Save save = saves(locked).player(player, "helixcore", "traits", V2);

        assertThat(save.state()).isEqualTo(State.UNREADABLE);
        assertThat(save.write("{}").error().code()).isEqualTo("Saves.Protected");
    }

    @Test
    void aFlushedValueIsThereWhenTheServerStartsAgain() {
        Path file = folder.resolve("players.json");
        Save save = saves(new JsonPlayerDataStore(file, log)).player(player, "helixcore", "traits", V2);

        save.write("{\"moon\":true}");
        assertThat(file).doesNotExist();
        assertThat(save.flush().isSuccess()).isTrue();

        assertThat(saves(new JsonPlayerDataStore(file, log))
                        .player(player, "helixcore", "traits", V2)
                        .read())
                .contains("{\"moon\":true}");
    }

    @Test
    void aFlushThatCannotReachTheDiskSaysSoUntilOneDoes() throws Exception {
        Path file = folder.resolve("players.json");
        Path blocked = Files.createDirectory(folder.resolve("players.json.tmp"));
        Save save = saves(new JsonPlayerDataStore(file, log)).player(player, "helixcore", "traits", V2);
        save.write("{\"moon\":true}");

        assertThat(save.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(save.flush().error().code()).isEqualTo("Saves.Failed");
        assertThat(save.read()).contains("{\"moon\":true}");

        Files.delete(blocked);
        assertThat(save.flush().isSuccess()).isTrue();
        assertThat(file).content().contains("moon");
    }

    @Test
    void aProtectedValueIsNotFlushedAlsoWhenNothingWasReadYet() {
        values.put(player, "helixcore", "traits", "{\"saveVersion\":9,\"data\":{}}");

        assertThat(saves(data)
                        .player(player, "helixcore", "traits", V2)
                        .flush()
                        .error()
                        .code())
                .isEqualTo("Saves.Protected");
    }

    @Test
    void threeHundredPlayersWithOneProblemLogItOnce() {
        SavesService saves = saves(data);
        for (int i = 0; i < 300; i++) {
            PlayerId one = PlayerId.of(UUID.randomUUID());
            values.put(one, "helixcore", "traits", "{\"saveVersion\":9,\"data\":{}}");
            saves.player(one, "helixcore", "traits", V2).read();
        }

        assertThat(log.lines).hasSize(1);
    }

    @Test
    void threadsShareOneUpgradeAndLoseNoWrite() throws Exception {
        for (int round = 0; round < 200; round++) {
            PlayerId one = PlayerId.of(UUID.randomUUID());
            AtomicInteger runs = new AtomicInteger();
            SaveFormat format = SaveFormat.version(1).upgrade(0, old -> {
                runs.incrementAndGet();
                Thread.yield();
                return "\"" + old + "\"";
            });
            values.put(one, "helixcore", "traits", "old");
            SavesService saves = saves(data);
            Callable<Object> read =
                    () -> saves.player(one, "helixcore", "traits", format).read();
            Callable<Object> write =
                    () -> saves.player(one, "helixcore", "traits", format).write("\"new\"");
            try (var pool = Executors.newFixedThreadPool(4)) {
                for (Future<Object> done : pool.invokeAll(List.of(read, write, read, read))) {
                    done.get();
                }
            }

            assertThat(runs).hasValue(1);
            assertThat(saves.player(one, "helixcore", "traits", format).read()).contains("\"new\"");
        }
    }

    private SavesService saves(PlayerData store) {
        return new SavesService(new DiskSaveFiles(log), new GsonSaveText(), store, java.util.List::of, log);
    }
}
