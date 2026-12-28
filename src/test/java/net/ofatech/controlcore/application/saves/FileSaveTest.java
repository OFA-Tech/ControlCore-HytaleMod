package net.ofatech.controlcore.application.saves;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.Save.State;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.DiskSaveFiles;
import net.ofatech.controlcore.infrastructure.persistence.GsonSaveText;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileSaveTest {

    private static final SaveFormat V1 = SaveFormat.version(1);
    private static final SaveFormat V3 = SaveFormat.version(3)
            .upgrade(0, old -> "[\"" + old.strip() + "\"]")
            .upgrade(1, old -> "{\"one\":" + old + "}")
            .upgrade(2, old -> "{\"two\":" + old + "}");

    @TempDir
    Path folder;

    private final RecordingLog log = new RecordingLog();
    private final FailingFiles files = new FailingFiles(new DiskSaveFiles(log));
    private final SavesService saves = new SavesService(files, new GsonSaveText(), new FakePlayerData(), List::of, log);
    private Path file;

    @BeforeEach
    void setUp() {
        file = folder.resolve("groups.json");
    }

    @Test
    void aMissingFileIsEmptyAndCanBeWritten() {
        Save save = saves.file("helixcore", file, V1);

        assertThat(save.state()).isEqualTo(State.EMPTY);
        assertThat(save.read()).isEmpty();
        assertThat(save.write("{\"a\":1}").isSuccess()).isTrue();

        assertThat(save.read()).contains("{\"a\":1}");
        assertThat(save.state()).isEqualTo(State.CURRENT);
        assertThat(reopened(V1).read()).contains("{\"a\":1}");
        assertThat(names()).containsExactly("groups.json");
    }

    @Test
    void everyStepRunsAndTheOriginalIsCopied() throws IOException {
        String original = "{\"saveVersion\":1,\"data\":[1]}";
        Files.writeString(file, original);

        Save save = saves.file("helixcore", file, V3);

        assertThat(save.read()).contains("{\"two\":{\"one\":[1]}}");
        assertThat(save.state()).isEqualTo(State.UPGRADED);
        assertThat(folder.resolve("groups.json.v1")).hasContent(original);
        assertThat(reopened(V3).state()).isEqualTo(State.CURRENT);
    }

    @Test
    void oldPlainTextReachesTheFirstStepAsItWas() throws IOException {
        Files.writeString(file, "moon=true\n");

        assertThat(saves.file("helixcore", file, V3).read()).contains("{\"two\":{\"one\":[\"moon=true\"]}}");
        assertThat(Files.readString(folder.resolve("groups.json.v0"))).isEqualTo("moon=true\n");
    }

    @Test
    void anEarlierCopyIsNeverReplaced() throws IOException {
        Files.writeString(folder.resolve("groups.json.v1"), "earlier copy");
        Files.writeString(file, "{\"saveVersion\":1,\"data\":[1]}");

        saves.file("helixcore", file, V3).read();

        assertThat(folder.resolve("groups.json.v1")).hasContent("earlier copy");
        assertThat(folder.resolve("groups.json.v1-2")).hasContent("{\"saveVersion\":1,\"data\":[1]}");
    }

    @Test
    void aFileWithoutAVersionIsProtectedWhenThereIsNoStepForIt() throws IOException {
        assertProtected("{\"groups\":[]}", V1, State.UPGRADE_FAILED);
    }

    @Test
    void aNewerFileIsNeverWrittenOver() throws IOException {
        assertProtected("{\"saveVersion\":9,\"data\":{}}", V3, State.NEWER);
        assertThat(log.contains("9")).isTrue();
    }

    @Test
    void writingBeforeReadingStillProtectsANewerFile() throws IOException {
        String original = "{\"saveVersion\":9,\"data\":{}}";
        Files.writeString(file, original);

        assertThat(saves.file("helixcore", file, V3).write("{}").error().code()).isEqualTo("Saves.Protected");
        assertThat(file).hasContent(original);
    }

    @Test
    void aStepThatFailsLeavesTheFileAlone() throws IOException {
        String original = "{\"saveVersion\":1,\"data\":{}}";
        for (SaveFormat format : List.of(
                SaveFormat.version(2).upgrade(1, old -> {
                    throw new IllegalStateException("boom");
                }),
                SaveFormat.version(2).upgrade(1, old -> {
                    throw new NoClassDefFoundError("boom");
                }),
                SaveFormat.version(2).upgrade(1, old -> {
                    throw new StackOverflowError();
                }),
                SaveFormat.version(2).upgrade(1, old -> "not json"),
                SaveFormat.version(2).upgrade(1, old -> null))) {
            Files.writeString(file, original);
            Save save = reopened(format);

            assertThat(save.read()).isEmpty();
            assertThat(save.state()).isEqualTo(State.UPGRADE_FAILED);
            assertThat(save.write("{}").error().code()).isEqualTo("Saves.Protected");
            assertThat(file).hasContent(original);
            assertThat(names()).containsExactly("groups.json");
        }
        assertThat(log.contains("helixcore")).isTrue();
        assertThat(log.contains("groups.json")).isTrue();
        assertThat(log.contains("version 1")).isTrue();
    }

    @Test
    void aFailedStepDoesNotRunAgainUntilTheFileChanges() throws IOException {
        AtomicInteger runs = new AtomicInteger();
        SaveFormat format = SaveFormat.version(2).upgrade(1, old -> {
            runs.incrementAndGet();
            return old.contains("bad") ? "not json" : old;
        });
        Files.writeString(file, "{\"saveVersion\":1,\"data\":\"bad\"}");
        Save save = saves.file("helixcore", file, format);

        save.read();
        save.read();
        assertThat(runs).hasValue(1);

        Files.writeString(file, "{\"saveVersion\":1,\"data\":\"good\"}");
        assertThat(save.read()).contains("\"good\"");
    }

    @Test
    void nothingIsUpgradedWhenTheCopyCannotBeMade() throws IOException {
        files.failCopy = true;
        assertProtected("{\"saveVersion\":1,\"data\":[1]}", V3, State.UPGRADE_FAILED);
    }

    @Test
    void theOriginalStaysWhenTheUpgradeCannotBeWritten() throws IOException {
        String original = "{\"saveVersion\":1,\"data\":[1]}";
        Files.writeString(file, original);
        files.failWrite = true;
        Save save = saves.file("helixcore", file, V3);

        assertThat(save.read()).isEmpty();
        assertThat(save.state()).isEqualTo(State.UPGRADE_FAILED);
        assertThat(file).hasContent(original);
    }

    @Test
    void aDamagedFileIsKeptUnderAnotherNameAndTheSaveStartsEmpty() throws IOException {
        Files.writeString(file, "{\"groups\":[1,2");
        Save save = saves.file("helixcore", file, V3);

        assertThat(save.read()).isEmpty();
        assertThat(save.state()).isEqualTo(State.DAMAGED);
        assertThat(names()).singleElement().asString().startsWith("groups.json.broken-");
        assertThat(save.read()).isEmpty();
        assertThat(save.state()).isEqualTo(State.DAMAGED);

        assertThat(save.write("{}").isSuccess()).isTrue();
        assertThat(save.state()).isEqualTo(State.CURRENT);
    }

    @Test
    void bytesThatAreNotTextAreDamaged() throws IOException {
        Files.write(file, new byte[] {(byte) 0xC3, (byte) 0x28});

        assertThat(saves.file("helixcore", file, V3).state()).isEqualTo(State.DAMAGED);
    }

    @Test
    void aDamagedFileThatCannotBeMovedIsNotWrittenOver() throws IOException {
        files.failMove = true;
        assertProtected("{\"groups\":[1,2", V3, State.UNREADABLE);
    }

    @Test
    void aFileThatCannotBeOpenedStaysProtectedUntilARestart() throws IOException {
        Files.createDirectory(file);
        Save save = saves.file("helixcore", file, V1);

        assertThat(save.state()).isEqualTo(State.UNREADABLE);
        Files.delete(file);
        Files.writeString(file, "{\"saveVersion\":1,\"data\":{}}");

        assertThat(save.read()).isEmpty();
        assertThat(save.write("{}").error().code()).isEqualTo("Saves.Protected");
    }

    @Test
    void writingWorksAgainOnceAnAdminTakesTheProtectedFileAway() throws IOException {
        Files.writeString(file, "{\"saveVersion\":9,\"data\":{}}");
        Save save = saves.file("helixcore", file, V1);
        assertThat(save.state()).isEqualTo(State.NEWER);

        Files.delete(file);

        assertThat(save.write("{}").isSuccess()).isTrue();
    }

    @Test
    void onlyJsonIsWritten() {
        Save save = saves.file("helixcore", file, V1);

        for (String bad : new String[] {"not json", "{\"a\":", "1, \"other\": 2", "", null}) {
            assertThat(save.write(bad).error().code()).isEqualTo("Saves.NotJson");
        }
        assertThat(file).doesNotExist();
    }

    @Test
    void aWriteThatFailsSaysSo() {
        files.failWrite = true;

        assertThat(saves.file("helixcore", file, V1).write("{}").error().code()).isEqualTo("Saves.Failed");
    }

    @Test
    void flushingAFileSaysWhetherTheLastWriteReachedTheDisk() throws IOException {
        Save save = saves.file("helixcore", file, V1);
        assertThat(save.flush().isSuccess()).isTrue();

        save.write("{\"a\":1}");
        assertThat(file).content().contains("\"a\":1");
        assertThat(save.flush().isSuccess()).isTrue();

        files.failWrite = true;
        save.write("{\"a\":2}");
        assertThat(save.flush().error().code()).isEqualTo("Saves.Failed");

        files.failWrite = false;
        save.write("{\"a\":3}");
        assertThat(save.flush().isSuccess()).isTrue();
    }

    @Test
    void aProtectedFileIsNotFlushed() throws IOException {
        Files.writeString(file, "{\"saveVersion\":9,\"data\":{}}");

        assertThat(saves.file("helixcore", file, V1).flush().error().code()).isEqualTo("Saves.Protected");
    }

    @Test
    void theSamePathGivesTheSameSave() {
        Save first = saves.file("helixcore", file, V1);

        assertThat(saves.file("helixcore", folder.resolve("x/../groups.json"), V1))
                .isSameAs(first);
        assertThatThrownBy(() -> saves.file("helixcore", file, V3)).isInstanceOf(DomainException.class);
    }

    @Test
    void aFormatWithAGapIsRefusedAtOnce() {
        SaveFormat gap = SaveFormat.version(3).upgrade(1, old -> old);

        assertThatThrownBy(() -> saves.file("helixcore", file, gap)).isInstanceOf(DomainException.class);
    }

    private void assertProtected(String original, SaveFormat format, State state) throws IOException {
        Files.writeString(file, original);
        Save save = saves.file("helixcore", file, format);

        assertThat(save.read()).isEmpty();
        assertThat(save.state()).isEqualTo(state);
        assertThat(save.write("{}").error().code()).isEqualTo("Saves.Protected");
        assertThat(file).hasContent(original);
        assertThat(names()).containsExactly("groups.json");
    }

    private Save reopened(SaveFormat format) {
        return new SavesService(files, new GsonSaveText(), new FakePlayerData(), List::of, log)
                .file("helixcore", file, format);
    }

    private List<String> names() {
        try (var found = Files.list(folder)) {
            return found.map(path -> path.getFileName().toString()).sorted().toList();
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static final class FailingFiles implements SaveFiles {

        private final SaveFiles real;
        private boolean failCopy;
        private boolean failWrite;
        private boolean failMove;

        private FailingFiles(SaveFiles real) {
            this.real = real;
        }

        @Override
        public Stored read(Path path) {
            return real.read(path);
        }

        @Override
        public boolean write(Path path, String text) {
            return !failWrite && real.write(path, text);
        }

        @Override
        public void notMade(Path file) {}

        @Override
        public boolean copy(Path path, int version) {
            return !failCopy && real.copy(path, version);
        }

        @Override
        public boolean keep(Path file, String label, String text, int kept) {
            return real.keep(file, label, text, kept);
        }

        @Override
        public Optional<String> moveAside(Path path) {
            return failMove ? Optional.empty() : real.moveAside(path);
        }

        @Override
        public List<Copy> copies(Path path) {
            return real.copies(path);
        }

        @Override
        public boolean delete(Path copy) {
            return real.delete(copy);
        }
    }
}
