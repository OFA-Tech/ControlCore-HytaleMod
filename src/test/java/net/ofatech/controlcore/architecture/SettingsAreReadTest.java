package net.ofatech.controlcore.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Source-level check: every {@code settings.register(...)} in main code keeps its handle, and that handle's
 * {@code get(...)} sits in code that something calls.
 *
 * <p>It proves a read exists in the source and that the method holding it has a caller with the same name. It does not
 * prove the read is reached at run time, that the value is passed on to Hytale, or that a changed value is noticed
 * without a restart. Registration sites that are generated per HUD part, hub page, hub extension or link cannot be
 * followed by pattern, so they are listed in {@link #GENERATED} with the exact reading code, and their number is pinned.
 */
class SettingsAreReadTest {

    private static final Path MAIN = Path.of("src", "main", "java");

    private static final Pattern REGISTER = Pattern.compile("\\b(?:settings|registry)\\s*\\.\\s*register\\(");
    private static final Pattern ASSIGNED = Pattern.compile("(?:this\\.)?(\\w+)\\s*=\\s*$");
    private static final Pattern METHOD = Pattern.compile(
            "(?:public |private |protected |static |final |synchronized )*[\\w<>\\[\\],.?]+\\s+(\\w+)\\s*\\([^)]*\\)\\s*"
                    + "(?:throws [\\w, .]+)?\\{");
    private static final Set<String> NOT_METHODS = Set.of("if", "for", "while", "switch", "catch", "synchronized");
    private static final Set<String> LIFECYCLE = Set.of("start", "setup", "stop", "run", "accept", "apply");

    /** file name -> number of register sites, and the code that reads what they register. */
    private static final Map<String, Generated> GENERATED = Map.of(
            "HudService.java",
            new Generated(
                    4,
                    "rules.get(part).get()",
                    "settings.read(preferences.get(part).definition().id()",
                    "settings.read(element.preferenceId()"),
            "HubPages.java",
            new Generated(
                    1,
                    "switches.get(added.page().id()).enabled().get()",
                    "switches.get(added.page().id()).pinned().get()",
                    "switches.get(added.page().id()).order().get()"),
            "HubExtensions.java",
            new Generated(1, "enabled.get(added.extension().id()).get()"),
            "LinksService.java",
            new Generated(1, "entry.wanted.get()"),
            "RecolourService.java",
            new Generated(1, "colour.choice().get()"));

    private record Generated(int sites, String... reads) {}

    private static final List<String> CHECKED = new ArrayList<>();

    @Test
    void everyRegisteredSettingIsReadByCodeThatIsCalled() throws IOException {
        CHECKED.clear();
        assertThat(unread(MAIN)).as("registered settings nothing asks for").isEmpty();
        System.out.println("HANDLES CHECKED " + CHECKED.size() + " " + CHECKED);
        assertThat(CHECKED).as("the scan must really find the field handles").hasSizeGreaterThan(45);
    }

    @Test
    void findsASettingThatIsRegisteredButNeverAskedFor(@TempDir Path root) throws IOException {
        Files.writeString(root.resolve("DeadSettings.java"), """
                class DeadSettings {
                    private final Setting<Boolean> unused;
                    private final Setting<Boolean> viaAccessor;
                    private final Setting<Boolean> accessorNobodyCalls;
                    DeadSettings(SettingsRegistry settings) {
                        this.unused = settings.register(SettingDefinition.server("x", "unused", t, true)).value();
                        this.viaAccessor = settings.register(SettingDefinition.server("x", "used", t, true)).value();
                        this.accessorNobodyCalls =
                                settings.register(SettingDefinition.server("x", "lost", t, true)).value();
                    }
                    boolean used() { return viaAccessor.get(); }
                    boolean lost() { return accessorNobodyCalls.get(); }
                }
                """);
        Files.writeString(root.resolve("Caller.java"), """
                class Caller { DeadSettings settings; boolean go() { return settings.used(); } }
                """);
        assertThat(unread(root)).hasSize(2).anyMatch(s -> s.contains("unused")).anyMatch(s -> s.contains("lost"));
    }

    static List<String> unread(Path root) throws IOException {
        Map<Path, String> sources = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file :
                    files.filter(path -> path.toString().endsWith(".java")).toList()) {
                sources.put(file, withoutComments(Files.readString(file)));
            }
        }
        List<String> problems = new ArrayList<>();
        for (Map.Entry<Path, String> source : sources.entrySet()) {
            String name = source.getKey().getFileName().toString();
            String text = source.getValue();
            List<String> unassigned = new ArrayList<>();
            int sites = 0;
            Matcher register = REGISTER.matcher(text);
            while (register.find()) {
                if (!text.substring(register.end()).stripLeading().startsWith("SettingDefinition")) {
                    continue;
                }
                sites++;
                if (GENERATED.containsKey(name)) {
                    continue;
                }
                String before = text.substring(Math.max(0, register.start() - 80), register.start());
                Matcher assigned = ASSIGNED.matcher(before.stripTrailing() + " ");
                String problem = assigned.find()
                        ? check(name, assigned.group(1), text, sources)
                        : name + ": a register(...) whose handle is not kept in a field";
                if (problem != null) {
                    problems.add(problem);
                }
            }
            Generated generated = GENERATED.get(name);
            if (generated != null) {
                if (sites != generated.sites()) {
                    problems.add(name + ": " + sites + " register sites, " + generated.sites()
                            + " were reviewed; a new one must be followed by hand and listed in GENERATED");
                }
                for (String read : generated.reads()) {
                    if (!text.contains(read)) {
                        problems.add(name + ": the reading code '" + read + "' is gone");
                    }
                }
            }
        }
        return problems;
    }

    /** Null when the handle {@code field} is read in code that is called; else what is wrong. */
    private static String check(String file, String field, String text, Map<Path, String> sources) {
        List<String> names = new ArrayList<>(List.of(field));
        Matcher alias =
                Pattern.compile("(\\w+)\\s*=\\s*(?:this\\.)?" + field + "\\s*;").matcher(text);
        while (alias.find()) {
            names.add(alias.group(1));
        }
        String type = file.replace(".java", "");
        List<Integer> reads = new ArrayList<>();
        for (String name : names) {
            Matcher get = Pattern.compile("\\b" + name + "\\s*\\.\\s*get\\(").matcher(text);
            while (get.find()) {
                reads.add(get.start());
            }
        }
        CHECKED.add(file + ":" + field);
        if (reads.isEmpty()) {
            return file + ": " + field + " is registered but get() is never called on it";
        }
        List<String> held = new ArrayList<>();
        for (int read : reads) {
            String method = enclosingMethod(text, read);
            if (method == null || method.equals(type) || LIFECYCLE.contains(method)) {
                return null;
            }
            if (isCalled(method, type, text, sources)) {
                return null;
            }
            held.add(method);
        }
        return file + ": " + field + " is read only in " + held + ", which nothing calls";
    }

    private static boolean isCalled(String method, String type, String own, Map<Path, String> sources) {
        Pattern call = Pattern.compile("(?<!\\w)" + method + "\\s*\\(");
        Pattern declaration = Pattern.compile("[\\w>\\]]\\s+" + method + "\\s*\\([^)]*\\)\\s*(?:throws [\\w, .]+)?\\{");
        for (String text : sources.values()) {
            boolean sameType = text.contains(type);
            if (!sameType && method.length() <= 5) {
                continue;
            }
            int calls = 0;
            Matcher found = call.matcher(text);
            while (found.find()) {
                calls++;
            }
            Matcher declared = declaration.matcher(text);
            while (declared.find()) {
                calls--;
            }
            if (calls > 0 && (text != own || calls > 0)) {
                return true;
            }
        }
        return false;
    }

    private static String enclosingMethod(String text, int at) {
        String last = null;
        Matcher method = METHOD.matcher(text.substring(0, at));
        while (method.find()) {
            if (!NOT_METHODS.contains(method.group(1))) {
                last = method.group(1);
            }
        }
        return last;
    }

    private static String withoutComments(String text) {
        return text.replaceAll("(?s)/\\*.*?\\*/", " ").replaceAll("(?m)//.*$", "");
    }
}
