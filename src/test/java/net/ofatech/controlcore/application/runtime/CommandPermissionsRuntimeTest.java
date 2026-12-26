package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.ArgSpec;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.platform.Platform;
import net.ofatech.controlcore.domain.ports.platform.PortBinder;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.ErrorType;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.Test;

/**
 * Runs every registered command as an ordinary player, once with no right and once with only the right that
 * wiki/Commands.md names in its "Who" column (or section line), and checks that the command asks that right, refuses
 * without it and does not refuse with it. What it cannot see: rights that depend on the arguments (owner of a claim,
 * who is the target), commands whose refusal arrives later and as a message, and Hytale's own gate (see
 * {@link #hytaleGateIsChecked}).
 */
class CommandPermissionsRuntimeTest {

    private static final String BASE = "ofatech.controlcore.";
    private static final Pattern COMMAND = Pattern.compile("/(cc-[a-z-]+|open-admin-config|prefs)(?![a-z-])");
    private static final Pattern NODE = Pattern.compile("ofatech\\.controlcore\\.([a-z]+(?:\\.[a-z]+)*)");
    private static final Pattern ANYONE = Pattern.compile("any player|anyone|everyone");
    private static final Pattern CHOICE = Pattern.compile("^([a-z]+)(?:[:,]| or )");
    private static final Pattern SPLIT = Pattern.compile("(?<!\\\\)\\|");

    /** Nodes a command may accept besides the one its wiki line names; documented in the same line. */
    private static final Map<String, Set<String>> ALSO_ACCEPTED = Map.of(
            "cc-players",
            Set.of(
                    "bans",
                    "players.kick",
                    "players.gamemode",
                    "players.teleport",
                    "players.whitelist",
                    "players.mute",
                    "players.freeze",
                    "players.warn",
                    "players.reports"));

    private enum Kind {
        ANYONE,
        ADMIN,
        NODE,
        OTHER
    }

    private record Expectation(Kind kind, Set<String> nodes, String text) {}

    private record Outcome(Optional<Error> error, String threw, Set<String> asked) {

        boolean forbidden() {
            return error.map(e -> e.type() == ErrorType.FORBIDDEN).orElse(false);
        }

        String describe() {
            return threw != null
                    ? "threw " + threw
                    : error.map(e -> e.type() + " " + e.code()).orElse("success");
        }
    }

    @Test
    void everyCommandAsksTheRightTheWikiNames() throws IOException {
        Map<String, Expectation> wiki = wikiExpectations();
        Set<String> documentedNodes = documentedNodes();
        Map<String, CommandSpec> specs = registeredSpecs();
        List<String> problems = new ArrayList<>();
        Set<String> askedNodes = new TreeSet<>();
        Map<String, String> notChecked = new TreeMap<>();

        for (String name : specs.keySet()) {
            if (!wiki.containsKey(name)) {
                problems.add(name + ": registered, but not in wiki/Commands.md");
            }
        }
        for (String name : wiki.keySet()) {
            if (!specs.containsKey(name)) {
                problems.add(name + ": in wiki/Commands.md, but not registered");
            }
        }

        for (var entry : new TreeMap<>(specs).entrySet()) {
            String name = entry.getKey();
            Expectation expected = wiki.get(name);
            if (expected == null) {
                continue;
            }
            Outcome none = run(name, Set.of());
            askedNodes.addAll(none.asked());
            Optional<String> own = entry.getValue().permission();
            if (own.isPresent()) {
                askedNodes.add(own.get());
            }
            if (expected.kind() == Kind.OTHER) {
                notChecked.put(name, expected.text());
                continue;
            }
            if (expected.kind() == Kind.ANYONE) {
                if (own.isPresent()) {
                    problems.add(name + ": wiki says \"" + expected.text() + "\", but Hytale requires " + BASE
                            + own.get() + " (" + where(name) + ")");
                }
                if (none.forbidden()) {
                    problems.add(
                            name + ": wiki says \"" + expected.text() + "\", but a player with no right is refused");
                }
                if (!none.asked().isEmpty()) {
                    notChecked.put(name, "wiki says anyone, but it asks " + none.asked());
                }
                continue;
            }
            Set<String> accepted = new LinkedHashSet<>(expected.nodes());
            accepted.addAll(ALSO_ACCEPTED.getOrDefault(name, Set.of()));
            if (expected.kind() == Kind.ADMIN) {
                accepted = new LinkedHashSet<>(List.of("settings", "admin"));
            }
            if (own.isPresent()) {
                if (!accepted.contains(own.get())) {
                    problems.add(name + ": wiki names " + expected.nodes() + " (" + expected.text()
                            + "), but Hytale requires " + BASE + own.get() + " (" + where(name) + ")");
                }
            } else {
                if (none.asked().stream().noneMatch(accepted::contains)) {
                    problems.add(name + ": wiki names " + accepted + " (" + expected.text() + "), but it asks "
                            + none.asked() + " (" + where(name) + ")");
                }
                if (!none.forbidden()) {
                    notChecked.put(
                            name, "no right gives " + none.describe() + ", not a refusal; asked " + none.asked());
                }
            }
            if (expected.text().contains("` and `" + BASE)) {
                if (run(name, accepted).forbidden()) {
                    problems.add(name + ": refused with all of " + accepted);
                }
                for (String node : accepted) {
                    if (!run(name, Set.of(node)).forbidden()) {
                        problems.add(name + ": wiki asks for all of " + accepted + ", but " + node + " is enough");
                    }
                }
                continue;
            }
            for (String node : accepted) {
                Outcome only = run(name, Set.of(node));
                if (only.forbidden()) {
                    problems.add(name + ": with only " + node + " the command is refused (" + only.describe() + ")");
                }
            }
        }

        for (String node : askedNodes) {
            if (!documentedNodes.contains(node)) {
                problems.add("wiki/Permissions.md: node " + BASE + node
                        + " is asked in code but has no row in wiki/Permissions.md");
            }
        }

        System.out.println("NOT CHECKED (" + notChecked.size() + "):");
        notChecked.forEach((name, why) -> System.out.println("  " + name + ": " + why));
        assertThat(problems).as("commands that do not match the wiki").isEmpty();
    }

    /**
     * wiki/Permissions.md: {@code .admin} is the same as {@code .settings} and has every node below except debug. So a
     * player with only {@code .admin} runs every command that is not for debug, also those with a node of their own;
     * and no other single node opens a command whose own node it is not.
     */
    @Test
    void adminAloneRunsEveryCommandExceptDebugAndNoOtherNodeGetsMore() throws IOException {
        Map<String, Expectation> wiki = wikiExpectations();
        Set<String> documented = documentedNodes();
        List<String> problems = new ArrayList<>();
        int ran = 0;

        for (String name : new TreeMap<>(registeredSpecs()).keySet()) {
            Expectation expected = wiki.get(name);
            if (expected == null || expected.kind() == Kind.ANYONE || expected.kind() == Kind.OTHER) {
                continue;
            }
            Outcome none = run(name, Set.of());
            Outcome admin = run(name, Set.of("admin"));
            ran++;
            if (admin.threw() != null) {
                problems.add(name + ": with only admin " + admin.describe());
            }
            if (expected.nodes().contains("debug")) {
                if (!admin.forbidden() && none.forbidden()) {
                    problems.add(name + ": debug only, but admin alone is let in");
                }
            } else if (admin.forbidden()) {
                problems.add(name + ": admin alone is refused (" + admin.describe() + ")");
            }
            if (!none.forbidden()) {
                continue;
            }
            Set<String> accepted = new LinkedHashSet<>(expected.nodes());
            accepted.addAll(ALSO_ACCEPTED.getOrDefault(name, Set.of()));
            accepted.addAll(List.of("settings", "admin"));
            for (String node : documented) {
                if (!accepted.contains(node) && !run(name, Set.of(node)).forbidden()) {
                    problems.add(name + ": " + node + " alone is let in, but the guide names " + accepted);
                }
            }
        }

        assertThat(ran).as("commands checked").isGreaterThan(100);
        assertThat(problems).as("admin alone or other nodes").isEmpty();
    }

    /** Hytale gives a command that says nothing a node of its own; SpecCommand must open it explicitly. */
    @Test
    void hytaleGateIsChecked() throws IOException {
        String source = Files.readString(Path.of(
                "src/main/java/net/ofatech/controlcore/infrastructure/platforms/hytale/command/SpecCommand.java"));
        assertThat(source)
                .contains("requirePermission(basePermission + \".\" + node)")
                .contains("this::requireNoPermission");
    }

    private static String where(String name) {
        return "see the command class for " + name;
    }

    private Map<String, CommandSpec> registeredSpecs() {
        FakePlatform platform = new FakePlatform();
        ModRuntime runtime = new ModRuntime(platform, getClass().getClassLoader());
        try {
            runtime.setup();
            runtime.start();
            Map<String, CommandSpec> specs = new LinkedHashMap<>();
            platform.commands.commands.forEach((name, registered) -> specs.put(name, registered.spec()));
            return specs;
        } finally {
            runtime.shutdown();
        }
    }

    private Outcome run(String command, Set<String> granted) {
        FakePlatform platform = new FakePlatform();
        Spy spy = new Spy(platform, granted);
        platform.changeLog.append(new net.ofatech.controlcore.domain.model.history.ChangeRecord(
                1,
                java.time.Instant.now(),
                new net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor(Optional.empty(), "x"),
                net.ofatech.controlcore.domain.model.history.ChangeRecord.Source.COMMAND,
                net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind.MOD_ACTION,
                "x",
                "",
                "",
                false,
                0,
                Optional.empty()));
        ModRuntime runtime = new ModRuntime(spy, getClass().getClassLoader());
        try {
            runtime.setup();
            runtime.start();
            PlayerInfo subject = platform.players.join("Tester");
            PlayerInfo other = platform.players.join("Other");
            spy.subject = subject.id();
            CommandSpec spec = platform.commands.commands.get(command).spec();
            Map<String, Object> args = new HashMap<>();
            for (ArgSpec arg : spec.args()) {
                if (arg.required()) {
                    args.put(arg.name(), value(arg, other));
                }
            }
            try {
                Result<Reply> result = platform.commands.run(command, subject, args);
                return new Outcome(
                        result.isFailure() ? Optional.of(result.error()) : Optional.empty(), null, spy.asked);
            } catch (RuntimeException e) {
                return new Outcome(Optional.empty(), e.toString(), spy.asked);
            }
        } finally {
            runtime.shutdown();
        }
    }

    private static Object value(ArgSpec arg, PlayerInfo other) {
        return switch (arg.type()) {
            case PLAYER -> other;
            case INTEGER -> 1;
            case DECIMAL -> 1.0;
            case BOOLEAN -> true;
            case STRING, GREEDY_STRING ->
                switch (arg.name()) {
                    case "player" -> "Other";
                    case "length" -> "7d";
                    case "reason" -> "-";
                    case "age" -> "30";
                    case "rule" ->
                        arg.description().startsWith("key=value")
                                ? "name=x; when=join; do=message-all:hi"
                                : firstChoice(arg);
                    case "confirm" -> arg.description().startsWith("Type") ? "confirm" : firstChoice(arg);
                    default -> firstChoice(arg);
                };
        };
    }

    /** The argument's description lists its words ("on, off or status"): use the first, or a plain word. */
    private static String firstChoice(ArgSpec arg) {
        Matcher m = CHOICE.matcher(arg.description());
        return m.find() ? m.group(1) : "x";
    }

    private static final class Spy implements Platform {

        final FakePlatform inner;
        final Set<String> granted;
        final Set<String> asked = new TreeSet<>();
        volatile PlayerId subject;

        Spy(FakePlatform inner, Set<String> granted) {
            this.inner = inner;
            this.granted = granted;
        }

        @Override
        public String name() {
            return inner.name();
        }

        @Override
        public void bind(PortBinder binder) {
            Permissions spy = (player, node) -> {
                if (!player.equals(subject)) {
                    return false;
                }
                synchronized (asked) {
                    asked.add(node.startsWith(BASE) ? node.substring(BASE.length()) : node);
                }
                return granted.contains(node);
            };
            inner.bind(new PortBinder() {
                @Override
                public <T> void bind(Class<T> port, T implementation) {
                    if (port == Permissions.class) {
                        binder.bind(Permissions.class, spy);
                    } else {
                        binder.bind(port, implementation);
                    }
                }
            });
        }

        @Override
        public void connect(EventPublisher publisher) {
            inner.connect(publisher);
        }
    }

    private static Set<String> documentedNodes() throws IOException {
        Set<String> nodes = new HashSet<>();
        for (String line : Files.readAllLines(Path.of("wiki/Permissions.md"))) {
            if (line.startsWith("| `" + BASE)) {
                Matcher m = NODE.matcher(line);
                if (m.find()) {
                    nodes.add(m.group(1));
                }
            }
        }
        return nodes;
    }

    private static Map<String, Expectation> wikiExpectations() throws IOException {
        Map<String, Expectation> result = new LinkedHashMap<>();
        StringBuilder intro = new StringBuilder();
        String lastText = "";
        boolean hasWho = false;
        boolean inFence = false;
        for (String line : Files.readAllLines(Path.of("wiki/Commands.md"))) {
            if (line.startsWith("## ")) {
                intro.setLength(0);
                lastText = "";
                continue;
            }
            if (line.startsWith("```")) {
                inFence = !inFence;
                continue;
            }
            if (inFence) {
                Matcher m = COMMAND.matcher(line.startsWith("/") ? line.split(" ")[0] : "");
                if (m.find()) {
                    result.putIfAbsent(m.group(1), classify(lastText));
                }
                continue;
            }
            if (line.startsWith("|")) {
                String[] cells =
                        SPLIT.split(line.strip().replaceFirst("^\\|", "").replaceFirst("\\|$", ""), -1);
                if (cells[0].strip().equals("Command")) {
                    hasWho = cells.length >= 3 && cells[1].strip().equals("Who");
                    continue;
                }
                if (cells[0].strip().startsWith("---")) {
                    continue;
                }
                Matcher m = COMMAND.matcher(cells[0]);
                Expectation expectation = classify(hasWho ? cells[1] : intro.toString());
                while (m.find()) {
                    result.putIfAbsent(m.group(1), expectation);
                }
            } else if (!line.isBlank()) {
                intro.append(' ').append(line);
                lastText = line;
            }
        }
        return result;
    }

    private static Expectation classify(String text) {
        String lower = text.toLowerCase();
        Set<String> nodes = new LinkedHashSet<>();
        Matcher m = NODE.matcher(text);
        while (m.find()) {
            nodes.add(m.group(1));
        }
        if (lower.contains("anyone allowed") || lower.contains("anyone who may")) {
            return new Expectation(Kind.OTHER, nodes, text.strip());
        }
        if (!nodes.isEmpty()) {
            return nodes.equals(Set.of("settings"))
                    ? new Expectation(Kind.ADMIN, nodes, text.strip())
                    : new Expectation(Kind.NODE, nodes, text.strip());
        }
        if (ANYONE.matcher(lower).find()) {
            return new Expectation(Kind.ANYONE, nodes, text.strip());
        }
        if (Pattern.compile("\\badmins\\b").matcher(lower).find()) {
            return new Expectation(Kind.ADMIN, nodes, text.strip());
        }
        return new Expectation(Kind.OTHER, nodes, text.strip());
    }
}
