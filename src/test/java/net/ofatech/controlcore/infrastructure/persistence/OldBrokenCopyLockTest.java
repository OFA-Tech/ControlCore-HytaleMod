package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.settings.SettingPermission;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * ControlCore 0.22.2 and older moved a damaged SettingPermissions.json aside to SettingPermissions.json.broken-time
 * and started with no rules. Without the file, such a copy locks settings to admins until the admin ends it.
 */
class OldBrokenCopyLockTest {

    private static final String RULES = "{\"setting:acme:moons\": {\"view\": \"secret.node\"}}";

    @TempDir
    private Path folder;

    private final RecordingLog log = new RecordingLog();

    private Path rules() {
        return folder.resolve("SettingPermissions.json");
    }

    private Path copy(long millis) throws IOException {
        return Files.writeString(folder.resolve("SettingPermissions.json.broken-" + millis), RULES);
    }

    private JsonSettingPermissionStore start() {
        return new JsonSettingPermissionStore(rules(), log);
    }

    private List<String> names() throws IOException {
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void aCopyAloneLocksAndNothingIsWrittenOrChanged() throws IOException {
        Path old = copy(1766000000000L);
        List<String> before = names();

        var store = start();

        assertThat(store.unreadable()).isTrue();
        assertThat(store.movedAside()).contains(old);
        assertThat(store.folderUnlisted()).isFalse();
        // Not "kept as": the file was not moved and started empty, so Saves must not say it was.
        assertThat(store.problem()).contains(new OwnFiles.Problem(rules(), Optional.empty()));
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                .isFalse();
        assertThat(store.put("setting:acme:moons", SettingPermission.INHERIT)).isFalse();
        assertThat(names()).isEqualTo(before);
        assertThat(old).hasContent(RULES);
    }

    @Test
    void theLogNamesTheNewestCopyAndTheWaysOutAndNoRule() throws IOException {
        copy(1766000000000L);

        start();

        assertThat(log.lines)
                .anyMatch(line -> line.contains("SettingPermissions.json.broken-1766000000000")
                        && line.contains("rename")
                        && line.contains("SettingPermissions.json to start with no rules")
                        && line.contains("{}")
                        && line.contains("old rules are gone")
                        && line.contains("restart")
                        && line.contains("only admins"));
        assertThat(log.lines).noneMatch(line -> line.contains("secret.node"));
    }

    @Test
    void aReadableFileMakesOldCopiesMeanNothing() throws IOException {
        Path old = copy(1766000000000L);
        Files.writeString(rules(), "{\"setting:acme:moons\": {\"view\": \"everyone\"}}");

        var store = start();

        assertThat(store.unreadable()).isFalse();
        assertThat(store.movedAside()).isEmpty();
        assertThat(store.all()).containsKey("setting:acme:moons");
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone", "everyone")))
                .isTrue();
        assertThat(old).hasContent(RULES);
        assertThat(log.lines).noneMatch(line -> line.contains("broken-"));
    }

    @Test
    void aDamagedFileWithACopyStaysLockedAsItWasAndIsLeftWhereItIs() throws IOException {
        Path old = copy(1766000000000L);
        Files.writeString(rules(), "{ broken");

        var store = start();

        assertThat(store.unreadable()).isTrue();
        assertThat(store.movedAside()).isEmpty();
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                .isFalse();
        assertThat(rules()).hasContent("{ broken");
        assertThat(old).hasContent(RULES);
    }

    @Test
    void severalCopiesNameTheNewestByItsNumberNotByItsSpelling() throws IOException {
        copy(999);
        Path newest = copy(1000);
        copy(20);
        // Not copies of the rules: another name, no number, a later number of another kind of file.
        Files.writeString(folder.resolve("SettingPermissions.json.broken-abc"), "x");
        Files.writeString(folder.resolve("SettingPermissions.json.broken-"), "x");
        Files.writeString(folder.resolve("SettingPermissions.json.edited-5000"), "x");
        Files.writeString(folder.resolve("SettingValues.json.broken-7000"), "x");

        var store = start();

        assertThat(store.movedAside()).contains(newest);
        assertThat(log.lines).anyMatch(line -> line.contains("SettingPermissions.json.broken-1000"));
    }

    @Test
    void withNeitherAFileNorACopyANewServerStaysOpen() throws IOException {
        Files.writeString(folder.resolve("SettingPermissions.json.broken-abc"), "x");
        Files.writeString(folder.resolve("SettingPermissions.json.edited-5000"), "x");
        Files.writeString(folder.resolve("SettingPermissions.json.tmp"), "x");
        Files.writeString(folder.resolve("SettingValues.json.broken-7000"), "x");
        Files.createDirectory(folder.resolve("SettingPermissions.json.broken-8000"));

        var store = start();

        assertThat(store.unreadable()).isFalse();
        assertThat(store.problem()).isEmpty();
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                .isTrue();
        assertThat(rules()).exists();
    }

    @Test
    void aServerWithNoDataFolderYetStaysOpen() {
        Path later = folder.resolve("not-made-yet").resolve("SettingPermissions.json");

        var store = new JsonSettingPermissionStore(later, log);

        assertThat(store.unreadable()).isFalse();
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                .isTrue();
    }

    @Test
    void aRestartChangesNothingUntilTheAdminActs() throws IOException {
        Path old = copy(1766000000000L);
        assertThat(start().unreadable()).isTrue();

        var again = start();

        assertThat(again.unreadable()).isTrue();
        assertThat(again.movedAside()).contains(old);
        assertThat(old).hasContent(RULES);
        assertThat(rules()).doesNotExist();
    }

    @Test
    void repairingTheCopyAndRenamingItBackEndsTheLockAfterARestart() throws IOException {
        Path old = copy(1766000000000L);
        assertThat(start().unreadable()).isTrue();
        Files.writeString(old, "{\"setting:acme:moons\": {\"view\": \"everyone\"}}");
        Files.move(old, rules());

        var store = start();

        assertThat(store.unreadable()).isFalse();
        assertThat(store.all()).containsKey("setting:acme:moons");
    }

    @Test
    void writingEmptyBracesStartsWithNoRulesAndLeavesTheCopyAlone() throws IOException {
        Path old = copy(1766000000000L);
        assertThat(start().unreadable()).isTrue();
        Files.writeString(rules(), "{}");

        var store = start();

        assertThat(store.unreadable()).isFalse();
        assertThat(store.all()).isEmpty();
        assertThat(old).hasContent(RULES);
        assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                .isTrue();
        assertThat(start().unreadable()).isFalse();
        assertThat(old).hasContent(RULES);
    }

    @Test
    void deletingTheCopiesEndsTheLockAfterARestart() throws IOException {
        Path first = copy(1766000000000L);
        Path second = copy(1766000000001L);
        assertThat(start().unreadable()).isTrue();
        Files.delete(first);
        assertThat(start().unreadable()).isTrue();
        Files.delete(second);

        var store = start();

        assertThat(store.unreadable()).isFalse();
        assertThat(store.all()).isEmpty();
    }

    @Test
    void aFolderThatCannotBeListedCountsAsDamagedAndSaysSo() throws IOException {
        List<JsonSettingPermissionStore.Lister> failures = List.of(
                folder -> {
                    throw new IOException("denied");
                },
                folder -> Stream.of(folder).map(path -> {
                    throw new UncheckedIOException(new IOException("denied"));
                }));
        for (JsonSettingPermissionStore.Lister fails : failures) {
            log.lines.clear();

            var store = new JsonSettingPermissionStore(rules(), log, fails);

            assertThat(store.unreadable()).isTrue();
            assertThat(store.folderUnlisted()).isTrue();
            assertThat(store.movedAside()).isEmpty();
            assertThat(store.problem()).contains(new OwnFiles.Problem(rules(), Optional.empty()));
            assertThat(store.put("setting:acme:moons", SettingPermission.of("everyone")))
                    .isFalse();
            assertThat(rules()).doesNotExist();
            assertThat(log.lines)
                    .anyMatch(line -> line.contains("could not be listed")
                            && line.contains("counted as damaged")
                            && line.contains("only admins")
                            && line.contains("restart"));
        }
    }

    @Test
    void aFolderThatIsNotThereIsNotAFailureToList() {
        var store = new JsonSettingPermissionStore(rules(), log, folder -> {
            throw new NoSuchFileException(folder.toString());
        });

        assertThat(store.unreadable()).isFalse();
    }

    @Test
    void theFolderIsNotListedWhenTheFileIsThere() throws IOException {
        Files.writeString(rules(), "{}");

        var store = new JsonSettingPermissionStore(rules(), log, folder -> {
            throw new AssertionError("listed");
        });

        assertThat(store.unreadable()).isFalse();
    }
}
