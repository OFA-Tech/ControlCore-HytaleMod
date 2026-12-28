package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.HubShortcutsApi;
import net.ofatech.controlcore.domain.event.ShortcutsChanged;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.fakes.RecordingCommandRunner.Run;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubShortcutsRuntimeTest extends RuntimeTestBase {

    private static final String HOME = "controlcore:home";
    private static final Shortcut DAY = Shortcut.of("Day", "time set day");
    private static final Shortcut STOP = Shortcut.of("Stop", "stop").withConfirm();

    private PlayerInfo admin;
    private PlayerInfo guest;
    private HubShortcutsApi shortcuts;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), List.of("settings", "admin"));
        shortcuts = ControlCoreApi.get().hub().shortcuts();
    }

    @Test
    void aPressRunsTheCommandAsThePlayerWhoClicked() {
        shortcuts.add(DAY);

        press(open(admin), "Day");

        assertThat(platform.commandRunner.runs).containsExactly(new Run(admin.id(), "time set day"));
    }

    @Test
    void aShortcutThatAsksFirstNeedsTwoPresses() {
        shortcuts.add(STOP);
        HubView hub = open(admin);

        press(hub, "Stop");
        assertThat(platform.commandRunner.runs).isEmpty();

        press(hub, "Stop");
        assertThat(platform.commandRunner.runs).containsExactly(new Run(admin.id(), "stop"));
    }

    @Test
    void onlyAdminsSeeAndRunThem() {
        shortcuts.add(DAY);

        assertThat(buttons(open(admin)))
                .extracting(button -> button.label().fallbackText())
                .containsExactly("Day");
        assertThat(buttons(open(guest))).isEmpty();
        assertThat(shortcuts.actingFor(guest.id()).list()).isEmpty();
        assertThat(shortcuts.run(guest.id(), "Day").error().code()).isEqualTo("Hub.ShortcutsForbidden");
        assertThat(platform.commandRunner.runs).isEmpty();
    }

    @Test
    void anAdminWhoLosesTheRightCannotPressAButtonAlreadyOnTheScreen() {
        shortcuts.add(DAY);
        HubView hub = open(admin);
        String drawn = button(hub, "Day");

        platform.deniedNodesFor.put(admin.id(), List.of("settings", "admin"));
        click(hub, drawn);

        assertThat(platform.commandRunner.runs).isEmpty();
    }

    @Test
    void aButtonDrawnBeforeItsCommandChangedDoesNotRunTheNewOne() {
        shortcuts.add(DAY);
        HubView hub = open(admin);
        String drawn = button(hub, "Day");
        shortcuts.edit("Day", Shortcut.of("Day", "stop"));

        assertThat(click(hub, drawn).notice()).isEqualTo("That is no longer available.");
        assertThat(platform.commandRunner.runs).isEmpty();

        press(hub, "Day");
        assertThat(platform.commandRunner.runs).containsExactly(new Run(admin.id(), "stop"));
    }

    @Test
    void aCommandThatChangedBetweenTheTwoPressesDoesNotRun() {
        shortcuts.add(STOP);
        HubView hub = open(admin);
        String drawn = button(hub, "Stop");
        click(hub, drawn);
        shortcuts.edit("Stop", Shortcut.of("Stop", "op add Guest").withConfirm());

        click(hub, drawn);
        press(hub, "Stop");

        assertThat(platform.commandRunner.runs).isEmpty();
    }

    @Test
    void onlyAdminsChangeThemThroughTheApiAndTheCommands() {
        shortcuts.add(DAY);
        HubShortcutsApi asGuest = shortcuts.actingFor(guest.id());

        assertThat(asGuest.add(STOP).error().code()).isEqualTo("Hub.ShortcutsForbidden");
        assertThat(asGuest.edit("Day", STOP).error().code()).isEqualTo("Hub.ShortcutsForbidden");
        assertThat(asGuest.remove("Day").error().code()).isEqualTo("Hub.ShortcutsForbidden");
        assertThat(run("cc-shortcuts", guest, Map.of())).isFalse();
        assertThat(run("cc-shortcut-add", guest, Map.of("name", "Night", "command", "time set night")))
                .isFalse();
        assertThat(run("cc-shortcut-edit", guest, Map.of("name", "Day", "command", "stop")))
                .isFalse();
        assertThat(run("cc-shortcut-remove", guest, Map.of("name", "Day"))).isFalse();
        assertThat(shortcuts.list()).containsExactly(DAY);
    }

    @Test
    void theCommandsAddEditAndRemove() {
        assertThat(run("cc-shortcut-add", admin, Map.of("name", "Day", "command", "/time set day")))
                .isTrue();
        assertThat(shortcuts.list()).containsExactly(DAY);

        assertThat(run("cc-shortcut-edit", admin, Map.of("name", "day", "command", "time set noon")))
                .isTrue();
        assertThat(shortcuts.list()).containsExactly(Shortcut.of("Day", "time set noon"));

        assertThat(run("cc-shortcut-remove", admin, Map.of("name", "DAY"))).isTrue();
        assertThat(shortcuts.list()).isEmpty();
    }

    @Test
    void theCommandsTakeQuotedTextBecauseHytaleLeavesTheQuotesOn() {
        assertThat(run(
                        "cc-shortcut-add",
                        admin,
                        Map.of("name", "\"Set day\"", "command", "\"/time set day\"", "confirm", true)))
                .isTrue();
        assertThat(shortcuts.list())
                .containsExactly(Shortcut.of("Set day", "time set day").withConfirm());

        assertThat(run(
                        "cc-shortcut-edit",
                        admin,
                        Map.of("name", "\"set day\"", "command", "\"time set noon\"", "rename", "Noon")))
                .isTrue();
        assertThat(shortcuts.list())
                .containsExactly(Shortcut.of("Noon", "time set noon").withConfirm());

        assertThat(run("cc-shortcut-remove", admin, Map.of("name", "\"Noon\""))).isTrue();
        assertThat(shortcuts.list()).isEmpty();
    }

    @Test
    void anEmptyNameOrCommandIsRefusedWithAMessage() {
        var noName = platform.commands.run("cc-shortcut-add", admin, Map.of("name", "\"\"", "command", "stop"));
        var noCommand = platform.commands.run("cc-shortcut-add", admin, Map.of("name", "Stop", "command", "\"/\""));

        assertThat(noName.error().code()).isEqualTo("Hub.ShortcutEmpty");
        assertThat(noCommand.error().code()).isEqualTo("Hub.ShortcutEmpty");
        assertThat(shortcuts.list()).isEmpty();
    }

    @Test
    void aNameIsUsedOnceWhateverItsCase() {
        shortcuts.add(DAY);
        shortcuts.add(STOP);

        assertThat(shortcuts.add(Shortcut.of("dAY", "stop")).error().code()).isEqualTo("Hub.ShortcutExists");
        assertThat(shortcuts.edit("Stop", DAY).error().code()).isEqualTo("Hub.ShortcutExists");
        assertThat(shortcuts.edit("Day", Shortcut.of("day", "time set noon")).isSuccess())
                .isTrue();
        assertThat(shortcuts.remove("Night").error().code()).isEqualTo("Hub.UnknownShortcut");
        assertThat(shortcuts.list()).containsExactly(Shortcut.of("day", "time set noon"), STOP);
    }

    @Test
    void changesAreAnnouncedAndCanBeRolledBackFromHistory() {
        List<ShortcutsChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(ShortcutsChanged.class, heard::add);
        shortcuts.actingFor(admin.id()).add(DAY);
        shortcuts.actingFor(admin.id()).edit("Day", Shortcut.of("Noon", "time set noon"));
        HistoryApi history = ControlCoreApi.get().history();

        List<HistoryApi.Change> changes = history.list(Optional.of(HistoryApi.Kind.SHORTCUT), "", 5);
        assertThat(changes).hasSize(2);
        assertThat(heard).hasSize(2);

        assertThat(history.rollback(changes.getFirst().id()).isSuccess()).isTrue();
        assertThat(shortcuts.list()).containsExactly(DAY);
        assertThat(history.rollback(changes.getLast().id()).isSuccess()).isTrue();
        assertThat(shortcuts.list()).isEmpty();
        assertThat(heard).hasSize(4);
    }

    private boolean run(String command, PlayerInfo player, Map<String, Object> args) {
        return platform.commands.run(command, player, args).isSuccess();
    }

    private static HubView.View click(HubView hub, String elementId) {
        return hub.click(HOME, "", elementId, Optional.empty()).orElseThrow();
    }

    private static void press(HubView hub, String name) {
        click(hub, button(hub, name));
    }

    private static String button(HubView hub, String name) {
        return buttons(hub).stream()
                .filter(button -> button.label().fallbackText().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private static List<HubButton> buttons(HubView hub) {
        return hub.current().elements().stream()
                .filter(Buttons.class::isInstance)
                .filter(row -> !row.id().equals("people-open"))
                .flatMap(row -> ((Buttons) row).buttons().stream())
                .toList();
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }
}
