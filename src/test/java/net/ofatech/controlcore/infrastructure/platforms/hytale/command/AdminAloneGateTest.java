package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandSender;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

/**
 * Hytale's gate in front of every registered command, over the commands the mod really registers. wiki/Permissions.md:
 * {@code .admin} is the same as {@code .settings} and opens everything but the debug commands; a node opens only what
 * is its own.
 */
class AdminAloneGateTest {

    private static final String BASE = "ofatech.controlcore";
    private static final Pattern NODE = Pattern.compile("^\\| `" + BASE + "\\.([a-z.]+)`");
    private static final Set<String> DEBUG_COMMANDS = Set.of("cc-input-probe", "cc-key-probe");

    private final RecordingLog log = new RecordingLog();

    @Test
    void adminAloneOpensEveryCommandButDebugAndSettingsDoesTheSame() throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, CommandSpec> specs = registeredSpecs();

        specs.forEach((name, spec) -> {
            boolean debug = DEBUG_COMMANDS.contains(name);
            for (String holder : List.of("admin", "settings")) {
                if (gate(spec).hasPermission(holding(BASE + "." + holder)) == debug) {
                    problems.add(name + ": with only ." + holder + " the gate says " + !debug);
                }
            }
        });

        assertThat(specs).hasSizeGreaterThan(100).containsKeys(DEBUG_COMMANDS.toArray(String[]::new));
        assertThat(problems).isEmpty();
    }

    @Test
    void aNodeOpensOnlyTheCommandsThatAskForIt() throws IOException {
        List<String> problems = new ArrayList<>();
        Map<String, CommandSpec> specs = registeredSpecs();
        Set<String> opened = new TreeSet<>();

        for (String node : documentedNodes()) {
            specs.forEach((name, spec) -> {
                String asked = node.equals("admin") ? "settings" : node;
                boolean own = spec.permission().filter(asked::equals).isPresent();
                boolean open = spec.permission().isEmpty();
                boolean says = gate(spec).hasPermission(holding(BASE + "." + node));
                if (says != (own || open)) {
                    problems.add(name + ": with only ." + node + " the gate says " + says);
                }
                if (own) {
                    opened.add(node);
                }
            });
        }

        assertThat(opened).contains("settings", "debug");
        assertThat(problems).isEmpty();
    }

    private SpecCommand gate(CommandSpec spec) {
        return new SpecCommand(spec, context -> null, BASE, log);
    }

    private static Map<String, CommandSpec> registeredSpecs() {
        FakePlatform platform = new FakePlatform();
        ModRuntime runtime = new ModRuntime(platform, AdminAloneGateTest.class.getClassLoader());
        try {
            runtime.setup();
            runtime.start();
            Map<String, CommandSpec> specs = new TreeMap<>();
            platform.commands.commands.forEach((name, registered) -> specs.put(name, registered.spec()));
            return specs;
        } finally {
            runtime.shutdown();
        }
    }

    private static Set<String> documentedNodes() throws IOException {
        Set<String> nodes = new TreeSet<>();
        for (String line : Files.readAllLines(Path.of("wiki/Permissions.md"))) {
            Matcher m = NODE.matcher(line);
            if (m.find()) {
                nodes.add(m.group(1));
            }
        }
        return nodes;
    }

    private static CommandSender holding(String... nodes) {
        Set<String> held = Set.of(nodes);
        return new CommandSender() {
            @Override
            public String getUsername() {
                return "u";
            }

            @Override
            public UUID getUuid() {
                return new UUID(0, 1);
            }

            @Override
            public boolean hasPermission(String id) {
                return held.contains(id);
            }

            @Override
            public boolean hasPermission(String id, boolean def) {
                return held.contains(id);
            }

            @Override
            public void sendMessage(Message message) {}
        };
    }
}
