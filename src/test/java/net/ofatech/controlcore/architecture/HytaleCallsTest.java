package net.ofatech.controlcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** What no test without the game would notice: calls that throw or freeze on a real server. */
class HytaleCallsTest {

    private static final String WORLD_NAME = "(?i:\\w*world\\w*)(?:\\([^()]*\\))?";
    private static final Pattern DECLARED_WORLD =
            Pattern.compile("\\bWorld\\s+(\\w+)|\\bvar\\s+(\\w+)\\s*=[^;]*getWorld\\(");
    private static final Pattern ASYNC = Pattern.compile("Async\\s*\\(");

    @Test
    void onlyWorldTasksHandsWorkToAWorld() throws IOException {
        assertThat(sources())
                .filteredOn(source -> !source.getKey().equals("WorldTasks.java"))
                .filteredOn(source -> handsWorkToAWorld(source.getValue()))
                .extracting(Map.Entry::getKey)
                .isEmpty();
    }

    @Test
    void theCheckSeesAWorldUnderAnyName() {
        assertThat(List.of(
                        "world.execute(task);",
                        "Universe.get().getDefaultWorld().execute(task);",
                        "World target = here(); target.execute(task);",
                        "var here = store.getExternalData().getWorld(); run(here::execute);",
                        "CompletableFuture.runAsync(() -> { a(); b(); }, world);",
                        "World w = here(); done.thenAcceptAsync(x -> use(x, 1), w);"))
                .allMatch(HytaleCallsTest::handsWorkToAWorld);
        assertThat(List.of(
                        "later.execute(work);",
                        "CompletableFuture.runAsync(() -> read(world), pool);",
                        "World world = here(); WorldTasks.run(world, task);"))
                .noneMatch(HytaleCallsTest::handsWorkToAWorld);
    }

    private static boolean handsWorkToAWorld(String source) {
        Set<String> names = new LinkedHashSet<>(List.of(WORLD_NAME));
        DECLARED_WORLD
                .matcher(source)
                .results()
                .forEach(found -> names.add(Pattern.quote(found.group(1) != null ? found.group(1) : found.group(2))));
        String world = "(?:" + String.join("|", names) + ")";
        if (Pattern.compile("\\b" + world + "\\s*(\\.\\s*execute\\s*\\(|::\\s*execute\\b)")
                .matcher(source)
                .find()) {
            return true;
        }
        Pattern lastArgument = Pattern.compile(",\\s*" + world + "\\s*$");
        return ASYNC.matcher(source)
                .results()
                .anyMatch(call ->
                        lastArgument.matcher(arguments(source, call.end())).find());
    }

    private static String arguments(String source, int from) {
        int depth = 1;
        int at = from;
        while (at < source.length() && depth > 0) {
            char c = source.charAt(at++);
            depth += c == '(' ? 1 : c == ')' ? -1 : 0;
        }
        return source.substring(from, Math.max(from, at - 1));
    }

    @Test
    void thePluginManagerIsOnlyAskedByTheReadingAndAtSetup() throws IOException {
        Pattern ask = Pattern.compile("PluginManager\\s*\\.\\s*get\\(");
        Map<String, Long> asked = new LinkedHashMap<>();
        for (var source : sources()) {
            long calls = ask.matcher(source.getValue()).results().count();
            if (calls > 0) {
                asked.put(source.getKey(), calls);
            }
        }

        // HytaleModLookup is only used at setup.
        assertThat(asked).containsOnly(Map.entry("HytaleModCatalog.java", 1L), Map.entry("HytaleModLookup.java", 1L));

        String catalog = Files.readString(Path.of(
                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/mods/HytaleModCatalog.java"));
        String reading = catalog.substring(catalog.indexOf("readPlugins() {"));
        assertThat(ask.matcher(reading.substring(0, reading.indexOf("\n    }"))).find())
                .as("the reading method asks")
                .isTrue();
        assertThat(Pattern.compile("\\breadPlugins\\b")
                        .matcher(catalog)
                        .results()
                        .count())
                .as("its declaration and the snapshot's reference, nothing else")
                .isEqualTo(2);
    }

    // Its constructor reads the real plugin manager, so no test can build it.
    @Test
    void theModCatalogRenewsItsSnapshotWhileTheServerRuns() throws IOException {
        String catalog = Files.readString(
                        Path.of(
                                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/mods/HytaleModCatalog.java"))
                .replaceAll("\\s+", "");

        assertThat(catalog).contains("scheduler.schedule(RENEW_EVERY,RENEW_EVERY,snapshot::renew);");
    }

    private static java.util.Set<Map.Entry<String, String>> sources() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                sources.put(file.getFileName().toString(), Files.readString(file));
            }
        }
        return sources.entrySet();
    }

    // later() needs a live player, so no test can call it.
    @Test
    void workForLaterIsDrawnOnlyWhileThePageIsOpen() throws IOException {
        String page = Files.readString(Path.of(
                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/ui/ControlPanelPage.java"));

        assertThat(page.replaceAll("\\s+", "")).contains("onlyWhileOpen(()->isOpen(ref,store),work)");
    }

    // Neither can be called without a live server.
    @Test
    void leaveEventsAndPanelFailuresAreWiredAsTheirTestedPartsExpect() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources()
                .forEach(
                        source -> sources.put(source.getKey(), source.getValue().replaceAll("\\s+", "")));

        assertThat(sources.get("HytaleGameEvents.java"))
                .contains(
                        "connections.left(publisher,Ids.player(ref),ref,Universe.get().getPlayer(ref.getUuid()));",
                        "connections.joined(publisher,Ids.player(ref),ref);");
        assertThat(sources.get("ControlPanelPage.java"))
                .contains("action.name(),Failures.withoutText(e));Failures.throwIfFatal(e);");
    }

    @Test
    void everyAdapterSomebodyWaitsForPassesADropOn() throws IOException {
        Map<String, String> passesOn = Map.of(
                "HytaleHudDisplay.java", "task,()->done.complete(false),log)",
                "HytaleWorlds.java", "()->tpsApplied.remove(name),log)",
                "HytalePlayerAdmin.java", "task,()->answer.dropped(whenMissing),log)",
                "HytaleSpawns.java", "task,()->answer.dropped(failure),log)",
                "HytaleWorldTimes.java", "task,()->answer.dropped(Optional.empty()),log)",
                "HytaleWorldWeathers.java", "task,()->answer.dropped(Restored.FAILED),log)",
                "HytalePages.java", "task,failed,log)",
                "ControlPanelPage.java", "task,gone,log)");
        Map<String, String> sources = new LinkedHashMap<>();
        sources()
                .forEach(
                        source -> sources.put(source.getKey(), source.getValue().replaceAll("\\s+", "")));

        passesOn.forEach((file, call) -> assertThat(sources.get(file)).as(file).contains(call));
    }

    @Test
    void panelFailuresAreLoggedWithoutTheirText() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources()
                .forEach(
                        source -> sources.put(source.getKey(), source.getValue().replaceAll("\\s+", "")));

        assertThat(sources.get("SettingRowEditor.java"))
                .contains("catch(RuntimeExceptione){log.error(\"Couldnotrefreshthecontrolpanelof\"+host.viewer()"
                        + ".getUsername(),Failures.withoutText(e));");
        assertThat(sources.get("PlayersTab.java")).contains("Failures.withoutText(failure)");
        assertThat(sources.get("PanelKeyDetect.java"))
                .contains("catch(Throwablee){", "Failures.withoutText(e));Failures.throwIfFatal(e);");
    }
}
