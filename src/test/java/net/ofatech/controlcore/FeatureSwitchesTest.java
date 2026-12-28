package net.ofatech.controlcore;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/**
 * CC-803: every class that acts without anyone pressing something (a game hook or a repeating task) is listed with the
 * setting that switches it off, or with the reason it needs none. A new one fails here until it is listed.
 */
class FeatureSwitchesTest {

    private static final Path MAIN = Path.of("src/main/java/net/ofatech/controlcore");

    private static final Pattern ACTS_ALONE = Pattern.compile(
            "registerSystem\\(|registerGlobal\\(|\\bregister\\(\\w+Event\\.class|TaskSchedule\\.every\\("
                    + "|scheduler\\.schedule\\(|scheduleBeside\\(|scheduleAtFixedRate\\(");

    private static final Map<String, String> SWITCHES = Map.of(
            "AutomationTask", "automation-enabled",
            "LagSpikeRecorder", "health-history",
            "SlowdownTask", "slowdown-protection",
            "TeleportRequestService", "teleport-requests",
            "HytaleEmptyHandInput", "empty-hand-keys");

    private static final Map<String, String> NEEDS_NONE = Map.ofEntries(
            Map.entry("AnnouncementTask", "announcements have their own on and off"),
            Map.entry("ModRuntime", "starts the repeating tasks, each listed here"),
            Map.entry("Scheduler", "the port the tasks run through"),
            Map.entry("SchedulerService", "a mod's own tasks"),
            Map.entry("HytaleScheduler", "runs the tasks, each listed here"),
            Map.entry("RestorePlanSeenTask", "only notes a restore an admin planned"),
            Map.entry("TrackingModule", "only shows what a mod asked to track"),
            Map.entry("WaitingTask", "only shows"),
            Map.entry("SituationWatch", "only chooses which HUD boxes show"),
            Map.entry("LinkedModsTask", "each link has its own switch"),
            Map.entry("MaintenanceTask", "idle until an admin starts maintenance"),
            Map.entry("PlayerDataFlushTask", "saves data"),
            Map.entry("PlayerControl", "watches only while an admin has an inventory open"),
            Map.entry("PlayerModeration", "holds only players an admin froze"),
            Map.entry("RestartTask", "idle until a restart is planned"),
            Map.entry("OutsideChangesTask", "only reads files an admin edited"),
            Map.entry("WorldsTask", "applies only what an admin set for a world"),
            Map.entry("HytaleDeathGate", "death rules are inert at default"),
            Map.entry("HytaleGameEvents", "tells ControlCore what happened in the game"),
            Map.entry("HytaleJoinGate", "refuses only banned or locked-out players"),
            Map.entry("HytaleLandGate", "refuses only on claimed land"),
            Map.entry("HytaleModCatalog", "only lists mods"),
            Map.entry("HytalePlayerContext", "only notes the time of a hit"));

    @Test
    void everyHookAndRepeatingTaskHasASwitchOrAReason() throws IOException {
        List<String> found;
        try (Stream<Path> files = Files.walk(MAIN)) {
            found = files.filter(path -> path.toString().endsWith(".java"))
                    .filter(path -> ACTS_ALONE.matcher(read(path)).find())
                    .map(path -> path.getFileName().toString().replace(".java", ""))
                    .toList();
        }

        assertThat(found)
                .containsExactlyInAnyOrderElementsOf(
                        Stream.concat(SWITCHES.keySet().stream(), NEEDS_NONE.keySet().stream())
                                .toList());
    }

    @Test
    void everyNamedSwitchIsAServerSetting() throws IOException {
        String code;
        try (Stream<Path> files = Files.walk(MAIN)) {
            code = String.join(
                    "\n",
                    files.filter(path -> path.toString().endsWith(".java"))
                            .map(FeatureSwitchesTest::read)
                            .toList());
        }

        for (String setting : SWITCHES.values()) {
            assertThat(code).containsPattern("\"controlcore\", \"" + setting + "\"");
        }
    }

    private static String read(Path path) {
        try {
            return Files.readString(path);
        } catch (IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }
}
