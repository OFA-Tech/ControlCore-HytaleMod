package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.ports.command.ArgSpec;
import net.ofatech.controlcore.domain.ports.command.ArgType;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.fakes.FakeCommandRegistrar;
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import org.junit.jupiter.api.Test;

class ParityDocTest extends RuntimeTestBase {

    private static final Path DOC = Path.of("docs", "parity.md");
    private static final Pattern COMMAND = Pattern.compile("`/([a-z][a-z-]*)");
    private static final Pattern API = Pattern.compile("([a-zA-Z]+)\\(\\)\\.([a-zA-Z]+)");

    private static final Set<String> API_ONLY_SECTIONS =
            Set.of("events", "scheduler", "sessions", "actions", "playerData");
    private static final Set<String> API_ONLY_METHODS = Set.of("actingFor", "register", "unregister");
    private static final Set<String> API_ONLY = Set.of(
            "settings().setModName",
            "settings().modName",
            "settings().setCategoryPermission",
            "settings().require",
            "settings().categoryPermission",
            "settings().onAnyChange",
            "players().rights",
            "permissions().has",
            "clashes().table",
            "links().askFirst",
            "links().askAll",
            "saves().file",
            "saves().player",
            "notifications().message",
            "notifications().broadcast",
            "notifications().toAdmins",
            "notifications().title",
            "notifications().titleAll");

    @Test
    void everyCommandInTheDocIsRegisteredAndEveryRegisteredCommandIsInTheDoc() throws IOException {
        runtime.setup();

        Set<String> documented = column("Command", COMMAND, matcher -> matcher.group(1));
        Set<String> registered = new TreeSet<>(platform.commands.commands.keySet());

        assertThat(registered).isNotEmpty();
        assertThat(documented).as("commands in docs/parity.md").isSubsetOf(registered);
        assertThat(registered).as("registered commands").isSubsetOf(documented);
    }

    @Test
    void everyRegisteredCommandHasAScreenInTheDoc() throws IOException {
        runtime.setup();
        Set<String> withScreen = new TreeSet<>();
        int command = -1;
        int panel = -1;
        for (String line : Files.readAllLines(DOC)) {
            if (!line.startsWith("|")) {
                command = panel = -1;
                continue;
            }
            List<String> cells =
                    Arrays.stream(line.split("\\|")).map(String::strip).toList();
            if (command < 0) {
                command = cells.indexOf("Command");
                panel = cells.indexOf("Panel (where)");
            } else if (panel >= 0 && !cells.get(panel).matches("-*|—")) {
                COMMAND.matcher(cells.get(command)).results().forEach(found -> withScreen.add(found.group(1)));
            }
        }

        assertThat(platform.commands.commands.keySet())
                .as("commands with a screen in docs/parity.md")
                .isNotEmpty()
                .allMatch(withScreen::contains);
    }

    @Test
    void everyCommandHasATranslatedDescription() {
        runtime.setup();
        var english = new BundledTranslations().messages(Texts.ENGLISH);

        assertThat(platform.commands.commands.keySet())
                .filteredOn(name -> !english.containsKey("controlcore.commands." + name + ".desc"))
                .isEmpty();
    }

    @Test
    void theWikiShowsEveryOptionalArgumentAsNameEqualsValue() throws IOException {
        runtime.setup();
        List<String> wiki = Files.readAllLines(Path.of("wiki", "Commands.md"));

        for (FakeCommandRegistrar.Registered command : platform.commands.commands.values()) {
            CommandSpec spec = command.spec();
            List<ArgSpec> optional =
                    spec.args().stream().filter(arg -> !arg.required()).toList();
            if (optional.isEmpty()) {
                continue;
            }
            List<String> lines = wiki.stream()
                    .filter(line -> line.startsWith("|"))
                    .filter(line -> line.contains("`/" + spec.name() + " ") || line.contains("`/" + spec.name() + "`"))
                    .toList();
            assertThat(lines).as("wiki/Commands.md rows for /%s", spec.name()).isNotEmpty();
            for (String line : lines) {
                for (ArgSpec arg : optional) {
                    assertThat(line)
                            .as("/%s shows optional %s as --%s=", spec.name(), arg.name(), arg.name())
                            .contains("--" + arg.name() + "=");
                }
            }
        }
    }

    /** Hytale gives such a text everything up to the end of the line, the {@code --name=value} parts included. */
    @Test
    void noCommandHasOptionalArgumentsAfterATextThatTakesTheRestOfTheLine() {
        runtime.setup();

        assertThat(platform.commands.commands.values())
                .extracting(FakeCommandRegistrar.Registered::spec)
                .filteredOn(spec ->
                        spec.args().stream().anyMatch(arg -> arg.required() && arg.type() == ArgType.GREEDY_STRING))
                .filteredOn(spec -> spec.args().stream().anyMatch(arg -> !arg.required()))
                .extracting(CommandSpec::name)
                .isEmpty();
    }

    @Test
    void everyApiMethodIsInTheDoc() throws IOException {
        Set<String> documented = column("API method", API, matcher -> matcher.group(1) + "()." + matcher.group(2));
        Set<String> methods = new TreeSet<>();
        for (Method section : ControlCoreApi.class.getMethods()) {
            Class<?> type = section.getReturnType();
            if (Modifier.isStatic(section.getModifiers())
                    || !type.isInterface()
                    || !type.getPackageName().equals(ControlCoreApi.class.getPackageName())
                    || API_ONLY_SECTIONS.contains(section.getName())) {
                continue;
            }
            for (Method method : type.getMethods()) {
                String name = section.getName() + "()." + method.getName();
                if (!Modifier.isStatic(method.getModifiers())
                        && !method.isSynthetic()
                        && !API_ONLY_METHODS.contains(method.getName())
                        && !API_ONLY.contains(name)) {
                    methods.add(name);
                }
            }
        }

        assertThat(methods).isNotEmpty();
        assertThat(documented).as("API methods in docs/parity.md").isSubsetOf(methods);
        assertThat(methods).as("API methods").isSubsetOf(documented);
    }

    private static Set<String> column(String header, Pattern pattern, Function<Matcher, String> name)
            throws IOException {
        Set<String> found = new TreeSet<>();
        int index = -1;
        for (String line : Files.readAllLines(DOC)) {
            if (!line.startsWith("|")) {
                index = -1;
                continue;
            }
            List<String> cells =
                    Arrays.stream(line.split("\\|")).map(String::strip).toList();
            if (index < 0) {
                index = cells.indexOf(header);
                continue;
            }
            if (index < cells.size()) {
                Matcher matcher = pattern.matcher(cells.get(index));
                while (matcher.find()) {
                    found.add(name.apply(matcher));
                }
            }
        }
        return found;
    }
}
