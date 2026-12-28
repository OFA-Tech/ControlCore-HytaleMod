package net.ofatech.controlcore;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.net.DatagramSocket;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Comparator;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import java.util.zip.ZipFile;
import org.junit.jupiter.api.Test;

/** Starts a real Hytale server with the built jar. It shows nothing a player sees or presses. */
class ServerSmokeTest {

    private static final String COMMANDS = "cc-diagnostics,cc-clashes,cc-saves,cc-snapshots,cc-settings-check,stop";

    @Test
    void startsCleanOnAFreshFolderAndAgainOverItsOwnFiles() throws Exception {
        Path jar = Path.of(System.getProperty("smoke.jar"));
        Path server = Path.of(System.getProperty("smoke.server"));
        Path assets = Path.of(System.getProperty("smoke.assets"));
        Path run = Path.of(System.getProperty("smoke.dir"));
        assumeTrue(Files.isRegularFile(server) && Files.isRegularFile(assets), "No Hytale server or assets here");

        // The server starts happily without our pages, texts or key files, so the jar is compared with the sources.
        Path resources = Path.of(System.getProperty("smoke.resources"));
        try (ZipFile zip = new ZipFile(jar.toFile());
                Stream<Path> files = Files.walk(resources)) {
            assertThat(files.filter(Files::isRegularFile)
                            .map(file -> resources.relativize(file).toString().replace('\\', '/'))
                            .filter(name -> zip.getEntry(name) == null))
                    .as("resources missing from the jar")
                    .isEmpty();
        }

        delete(run);
        Files.createDirectories(run.resolve("mods"));
        Files.copy(jar, run.resolve("mods").resolve(jar.getFileName()), StandardCopyOption.REPLACE_EXISTING);

        start(server, assets, run, "first.log");
        String second = start(server, assets, run, "second.log");

        assertThat(second.lines())
                .filteredOn(line -> line.contains("ControlCore"))
                .noneMatch(line -> line.contains("damaged") || line.contains("could not read"));
    }

    private static String start(Path server, Path assets, Path run, String name) throws Exception {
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
                        COMMANDS)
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
        String output = Files.readString(log, StandardCharsets.ISO_8859_1);
        assertThat(ended).as("stopped by itself, see %s", log).isTrue();
        assertThat(process.exitValue()).as("exit code, see %s", log).isZero();
        assertThat(output).contains("Hytale Server Booted!", "ControlCore started: setup ok");
        assertThat(output).doesNotContain("Command not found", "at net.ofatech.controlcore");
        // Hytale logs SEVERE lines about its own assets, so only ours count.
        assertThat(output.lines()).noneMatch(line -> line.contains("SEVERE") && line.contains("ControlCore"));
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
