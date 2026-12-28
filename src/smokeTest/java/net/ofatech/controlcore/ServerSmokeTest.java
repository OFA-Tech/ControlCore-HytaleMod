package net.ofatech.controlcore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.PathMatcher;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/** Starts a real Hytale server with the built jar. It shows nothing a player sees or presses. */
class ServerSmokeTest {

    private static final String COMMANDS = "cc-diagnostics,cc-clashes,cc-saves,cc-snapshots,cc-settings-check,stop";

    // Data written by the released 0.29.0 jar from console commands; Settings.json was then edited by hand.
    private static final String PREVIOUS_RELEASE = "/previous-release/OFATech_ControlCore";

    private static final String READ_OLD_DATA = "cc-get controlcore:welcome-message,cc-get controlcore:history-days,"
            + "cc-perms,cc-keys,cc-rules,cc-announce-list,cc-maintenance status,cc-snapshots,"
            + "cc-snapshot-diff oldsnap,cc-history,cc-saves,stop";

    private static FileChannel lock;

    // One run at a time uses these folders. The system drops the lock when its process ends, however it ends.
    @BeforeAll
    static void waitForAnotherRun() throws IOException {
        Path file = Path.of(System.getProperty("smoke.dir") + ".lock");
        Files.createDirectories(file.getParent());
        lock = FileChannel.open(file, StandardOpenOption.CREATE, StandardOpenOption.WRITE);
        lock.lock();
    }

    @AfterAll
    static void letTheNextRunIn() throws IOException {
        lock.close();
    }

    @Test
    void startsCleanOnAFreshFolderAndAgainOverItsOwnFiles() throws Exception {
        Path jar = Path.of(System.getProperty("smoke.jar"));
        Path server = Path.of(System.getProperty("smoke.server"));
        Path assets = Path.of(System.getProperty("smoke.assets"));
        Path run = Path.of(System.getProperty("smoke.dir"));
        assumeTrue(Files.isRegularFile(server) && Files.isRegularFile(assets), "No Hytale server or assets here");

        // The server starts happily without our pages, texts or key files, so the jar is compared with the sources.
        Path resources = Path.of(System.getProperty("smoke.resources"));
        // A runServer leaves its data among the sources; the jar leaves it out on purpose.
        List<PathMatcher> data = Stream.of(
                        System.getProperty("smoke.notpackaged").split(","))
                .map(glob -> FileSystems.getDefault().getPathMatcher("glob:" + glob))
                .toList();
        try (ZipFile zip = new ZipFile(jar.toFile());
                Stream<Path> files = Files.walk(resources)) {
            assertThat(files.filter(Files::isRegularFile)
                            .map(resources::relativize)
                            .filter(file -> data.stream().noneMatch(rule -> rule.matches(file)))
                            .map(file -> file.toString().replace('\\', '/'))
                            .filter(name -> zip.getEntry(name) == null))
                    .as("resources missing from the jar")
                    .isEmpty();
        }

        install(jar, run);
        start(server, assets, run, "first.log", COMMANDS);
        String second = start(server, assets, run, "second.log", COMMANDS);

        assertThat(second.lines())
                .filteredOn(line -> line.contains("ControlCore"))
                .noneMatch(line -> line.contains("damaged") || line.contains("could not read"));
    }

    @Test
    void keepsAndReadsThePreviousReleasesDataAfterAnUpgrade() throws Exception {
        Path jar = Path.of(System.getProperty("smoke.jar"));
        Path server = Path.of(System.getProperty("smoke.server"));
        Path assets = Path.of(System.getProperty("smoke.assets"));
        Path run = Path.of(System.getProperty("smoke.dir") + "-upgrade");
        assumeTrue(Files.isRegularFile(server) && Files.isRegularFile(assets), "No Hytale server or assets here");

        install(jar, run);
        Path old = Path.of(getClass().getResource(PREVIOUS_RELEASE).toURI());
        Path data = run.resolve("mods").resolve(old.getFileName().toString());
        List<Path> files;
        try (Stream<Path> paths = Files.walk(old)) {
            files = paths.filter(Files::isRegularFile).map(old::relativize).toList();
        }
        for (Path file : files) {
            Files.createDirectories(data.resolve(file).getParent());
            Files.copy(old.resolve(file), data.resolve(file));
        }

        String log = start(server, assets, run, "upgrade.log", READ_OLD_DATA);

        assertThat(log).contains("Control panel is disabled");
        assertThat(reply(log, "cc-get controlcore:welcome-message")).contains("Value: Kept from the previous release");
        assertThat(reply(log, "cc-get controlcore:history-days")).contains("Value: 3650");
        assertThat(reply(log, "cc-perms")).contains("setting:controlcore:welcome-message: see everyone");
        assertThat(reply(log, "cc-keys")).contains("oldkey: CTRL + O");
        assertThat(reply(log, "cc-rules")).contains("oldrule", "Old rule kept");
        assertThat(reply(log, "cc-announce-list")).contains("Old announcement kept");
        assertThat(reply(log, "cc-maintenance status")).contains("Maintenance on since");
        assertThat(reply(log, "cc-snapshots")).contains("oldsnap");
        assertThat(reply(log, "cc-snapshot-diff oldsnap")).contains("oldsnap matches the current state");
        assertThat(reply(log, "cc-history")).contains("Kept from the previous release", "Custom bind oldkey");
        assertThat(reply(log, "cc-saves")).contains("Every save is being kept.");
        assertThat(files).allSatisfy(file -> assertThat(data.resolve(file)).exists());
    }

    // The only proof that the real server hands failed writes to /cc-saves: the unit tests use a fake platform.
    @Test
    void saysWhichFileCouldNotBeSaved() throws Exception {
        Path jar = Path.of(System.getProperty("smoke.jar"));
        Path server = Path.of(System.getProperty("smoke.server"));
        Path assets = Path.of(System.getProperty("smoke.assets"));
        Path run = Path.of(System.getProperty("smoke.dir") + "-failed-save");
        assumeTrue(Files.isRegularFile(server) && Files.isRegularFile(assets), "No Hytale server or assets here");

        install(jar, run);
        // A folder where the temporary file goes makes every write of that file fail.
        Files.createDirectories(run.resolve("mods/OFATech_ControlCore/Maintenance.json.tmp"));

        String log = boot(server, assets, run, "failed-save.log", "cc-maintenance on,cc-saves,stop");

        assertThat(reply(log, "cc-saves"))
                .contains("Maintenance.json could not be saved")
                .doesNotContain("Every save is being kept");
    }

    /** What the console printed between one boot command and the next. */
    private static String reply(String log, String command) {
        String marker = "Console executed command: ";
        String[] after = log.split(marker + command + "\\R", 2);
        assertThat(after).as("%s ran", command).hasSize(2);
        return after[1].split(marker, 2)[0];
    }

    private static void install(Path jar, Path run) throws IOException {
        delete(run);
        Files.createDirectories(run.resolve("mods"));
        Files.copy(jar, run.resolve("mods").resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);
    }

    private static String start(Path server, Path assets, Path run, String name, String commands) throws Exception {
        String output = boot(server, assets, run, name, commands);
        // The end of setup, and a line a module writes while it starts.
        assertThat(output).contains("Hytale Server Booted!", "Set up on Hytale:", "Control panel is ");
        assertThat(output).doesNotContain("Command not found", "at net.ofatech.controlcore");
        // Hytale logs SEVERE lines about its own assets, so only ours count.
        assertThat(output.lines()).noneMatch(line -> line.contains("SEVERE") && line.contains("ControlCore"));
        return output;
    }

    private static String boot(Path server, Path assets, Path run, String name, String commands) throws Exception {
        int port;
        try (DatagramSocket free = new DatagramSocket(new InetSocketAddress("127.0.0.1", 0))) {
            port = free.getLocalPort();
        }
        Path log = run.resolve(name);
        Process process = new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", "java").toString(),
                        "-jar",
                        server.toString(),
                        "--assets",
                        assets.toString(),
                        "--bind",
                        "127.0.0.1:" + port,
                        "--disable-sentry",
                        "--boot-command",
                        commands)
                .directory(run.toFile())
                .redirectErrorStream(true)
                .redirectOutput(log.toFile())
                .start();
        boolean ended;
        try {
            ended = process.waitFor(4, TimeUnit.MINUTES);
        } finally {
            process.destroyForcibly();
        }
        // Without the console colours, so a reply can be told from the command before it.
        String output = Files.readString(log, StandardCharsets.ISO_8859_1).replaceAll("\u001B\\[[;\\d]*m", "");
        assertThat(ended).as("stopped by itself, see %s", log).isTrue();
        assertThat(process.exitValue()).as("exit code, see %s", log).isZero();
        return output;
    }

    private static void delete(Path dir) throws IOException {
        if (!Files.exists(dir)) {
            return;
        }
        try (Stream<Path> paths = Files.walk(dir)) {
            for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }
}
