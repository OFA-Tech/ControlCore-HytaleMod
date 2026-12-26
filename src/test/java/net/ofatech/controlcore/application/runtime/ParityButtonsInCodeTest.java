package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.players.PlayerAction;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import org.junit.jupiter.api.Test;

/**
 * Reads the source, not docs/parity.md. For the moderation commands (players, bans, whitelist, groups) it shows
 * that the button and the command reach the same operation: the form offers a {@link PlayerAction}, the viewer
 * routes that action to an operation, and the command calls that operation (or the same action). It reads text,
 * so it proves the routing by name; whether the button is shown to somebody is for the runtime tests.
 *
 * <p>Commands outside these areas are not read here: the name of what a screen calls is not the name of what the
 * command calls often enough that a text reading would "prove" the wrong things. docs/parity.md and
 * ParityDocTest say where those buttons are.
 */
class ParityButtonsInCodeTest extends RuntimeTestBase {

    private static final Path MAIN = Path.of("src", "main", "java", "net", "ofatech", "controlcore");
    private static final Path UI = MAIN.resolve(Path.of("infrastructure", "platforms", "hytale", "ui"));

    /** The command, the button actions that do it, the operation the viewer routes them to. */
    private record Reach(String command, List<PlayerAction> buttons, String operation) {}

    private static final List<Reach> REACH = List.of(
            new Reach("cc-ban", List.of(PlayerAction.BAN), "ban"),
            new Reach("cc-unban", List.of(PlayerAction.UNBAN), "unban"),
            new Reach("cc-kick", List.of(PlayerAction.KICK), "kickNamed"),
            new Reach("cc-mute", List.of(PlayerAction.MUTE_ADD), "mute"),
            new Reach("cc-unmute", List.of(PlayerAction.MUTE_REMOVE), "mute"),
            new Reach("cc-freeze", List.of(PlayerAction.FREEZE_ADD), "freeze"),
            new Reach("cc-unfreeze", List.of(PlayerAction.FREEZE_REMOVE), "freeze"),
            new Reach("cc-whitelist-add", List.of(PlayerAction.WHITELIST_ADD), "whitelist"),
            new Reach("cc-whitelist-remove", List.of(PlayerAction.WHITELIST_REMOVE), "whitelist"),
            new Reach("cc-op", List.of(PlayerAction.OP_ADD), "operator"),
            new Reach("cc-deop", List.of(PlayerAction.OP_REMOVE), "operator"),
            new Reach("cc-group", List.of(PlayerAction.GROUP_ADD, PlayerAction.GROUP_REMOVE), "group"),
            new Reach("cc-group", List.of(PlayerAction.GROUP_SET), "onlyGroup"),
            new Reach("cc-group-perm", List.of(PlayerAction.NODE_ADD, PlayerAction.NODE_REMOVE), "groupPermission"),
            new Reach("cc-note", List.of(PlayerAction.NOTE_ADD), "note"),
            new Reach("cc-strike", List.of(PlayerAction.WARN), "warn"),
            new Reach("cc-forget", List.of(PlayerAction.FORGET), "forget"));

    @Test
    void everyModerationCommandAndItsButtonReachTheSameOperation() throws IOException {
        runtime.setup();
        String form = read(UI.resolve("PlayerActionForm.java"));
        String viewer = read(MAIN.resolve(Path.of("application", "players", "PlayersViewer.java")));
        assertThat(form).as("the form offers the actions the rights allow").contains("PlayerAction.allowedBy(");
        assertThat(form).as("the form sends the action to the viewer").contains(".apply(");

        List<String> faults = new ArrayList<>();
        for (Reach reach : REACH) {
            assertThat(platform.commands.commands).containsKey(reach.command());
            String command = read(fileOf(reach.command()));
            for (PlayerAction button : reach.buttons()) {
                if (!routed(viewer, button, reach.operation())) {
                    faults.add(reach.command() + ": the viewer does not route " + button + " to " + reach.operation());
                }
            }
            boolean sameAction = reach.buttons().stream().anyMatch(b -> command.contains("PlayerAction." + b.name()));
            boolean sameOperation = Pattern.compile("(\\.|::)" + reach.operation() + "\\b")
                    .matcher(command)
                    .find();
            if (!sameAction && !sameOperation) {
                faults.add(reach.command() + ": the command calls neither " + reach.buttons() + " nor "
                        + reach.operation());
            }
        }
        assertThat(faults).isEmpty();
    }

    /** The commands that are not an action of the form: lists and the switch that requires the whitelist. */
    @Test
    void theListsAndTheWhitelistSwitchHaveTheirButtonsInTheCode() throws IOException {
        runtime.setup();
        String players = read(UI.resolve("PlayersTab.java"));
        String form = read(UI.resolve("PlayerActionForm.java"));

        assertThat(players).as("the filter dropdown").contains("view.filters()").contains(".matches(filter");
        assertThat(PlayersView.Filter.valueOf("BANNED")).isNotNull();
        assertThat(PlayersView.Filter.valueOf("WHITELISTED")).isNotNull();
        assertThat(read(fileOf("cc-bans"))).contains("bans.all()");
        assertThat(read(fileOf("cc-whitelist"))).contains("PlayersView.Entry::whitelisted");
        assertThat(players).as("Require whitelist").contains("view.requireWhitelist(");
        assertThat(read(fileOf("cc-whitelist-require"))).contains(".requireWhitelist(");
        assertThat(form).as("the groups the form lists").contains("view.groups()");
        assertThat(read(fileOf("cc-groups"))).contains("view.groups()");
    }

    @Test
    void everyButtonOfTheFormHasACommand() {
        List<PlayerAction> withCommand =
                REACH.stream().flatMap(reach -> reach.buttons().stream()).toList();

        assertThat(withCommand).containsExactlyInAnyOrder(PlayerAction.values());
    }

    private static boolean routed(String viewer, PlayerAction button, String operation) {
        int at = viewer.indexOf("case " + button.name());
        if (at < 0) {
            at = viewer.indexOf(", " + button.name() + " ->");
        }
        if (at < 0) {
            return false;
        }
        int end = viewer.indexOf(';', at);
        return Pattern.compile("\\b" + operation + "\\(")
                .matcher(viewer.substring(at, end))
                .find();
    }

    /** The source file whose spec is named so. */
    private static Path fileOf(String command) throws IOException {
        Map<String, Path> found = new java.util.HashMap<>();
        Pattern named = Pattern.compile("CommandSpec\\s*\\.named\\(\\s*\"" + Pattern.quote(command) + "\"");
        try (Stream<Path> all = Files.walk(MAIN)) {
            for (Path file :
                    all.filter(path -> path.toString().endsWith(".java")).toList()) {
                if (named.matcher(Files.readString(file)).find()) {
                    found.put(command, file);
                }
            }
        }
        assertThat(found).as("the source of /" + command).containsKey(command);
        return found.get(command);
    }

    private static String read(Path file) throws IOException {
        return Files.readString(file);
    }
}
