package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.HubShortcutsApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Field;
import net.ofatech.controlcore.domain.model.hub.HubElement.Toggle;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Changing shortcuts on Home, where every field is saved by its own button. */
class HubShortcutEditorRuntimeTest extends RuntimeTestBase {

    private static final Shortcut DAY = Shortcut.of("Day", "time set day");

    private PlayerInfo admin;
    private HubShortcutsApi shortcuts;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        shortcuts = ControlCoreApi.get().hub().shortcuts();
    }

    @Test
    void aNewShortcutIsNamedAfterItsCommandAndAsksFirst() {
        HubView hub = editor(admin);

        press(hub, fields(hub).getFirst().id(), "/time set day");

        assertThat(shortcuts.list())
                .containsExactly(Shortcut.of("time set day", "time set day").withConfirm());
        assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.SHORTCUT), "", 5))
                .hasSize(1);
    }

    @Test
    void anEmptyCommandAndATakenNameAreRefusedWithAMessage() {
        shortcuts.add(Shortcut.of("stop", "stop"));
        HubView hub = editor(admin);

        assertThat(press(hub, fields(hub).getFirst().id(), " / ").notice()).isEqualTo("Write a name and a command.");
        assertThat(press(hub, fields(hub).getFirst().id(), "stop").notice())
                .isEqualTo("There is already a shortcut named stop.");
        assertThat(shortcuts.list()).hasSize(1);
    }

    @Test
    void aCardOpensTheNameTheCommandAndTheSwitch() {
        shortcuts.add(DAY);
        HubView hub = opened(admin, "Day");

        press(hub, fields(hub).get(1).id(), "time set noon");
        press(hub, only(hub, Toggle.class).id(), "true");
        press(hub, fields(hub).get(0).id(), "Noon");

        assertThat(shortcuts.list())
                .containsExactly(Shortcut.of("Noon", "time set noon").withConfirm());
        assertThat(cardTitles(hub)).containsExactly("Noon");
    }

    @Test
    void removingAsksForASecondPress() {
        shortcuts.add(DAY);
        HubView hub = opened(admin, "Day");
        String remove = only(hub, Buttons.class).buttons().getFirst().id();

        press(hub, remove, null);
        assertThat(shortcuts.list()).hasSize(1);
        press(hub, remove, null);

        assertThat(shortcuts.list()).isEmpty();
        assertThat(cardTitles(hub)).isEmpty();
    }

    @Test
    void whatWasDrawnBeforeAnotherAdminChangedItChangesNothing() {
        shortcuts.add(DAY);
        HubView hub = opened(admin, "Day");
        String name = fields(hub).get(0).id();
        String remove = only(hub, Buttons.class).buttons().getFirst().id();
        press(hub, remove, null);
        Shortcut changed = Shortcut.of("Day", "stop");
        shortcuts.edit("Day", changed);

        assertThat(press(hub, remove, null).notice()).isEqualTo("That is no longer available.");
        assertThat(press(hub, name, "Night").notice()).isEqualTo("That is no longer available.");

        assertThat(shortcuts.list()).containsExactly(changed);
        assertThat(fields(hub).get(1).value()).isEqualTo("stop");
    }

    @Test
    void onlyAdminsHaveIt() {
        shortcuts.add(DAY);
        HubView hub = opened(admin, "Day");
        String name = fields(hub).get(0).id();

        platform.deniedNodesFor.put(admin.id(), List.of("settings", "admin"));

        press(hub, name, "Night");
        assertThat(shortcuts.list()).containsExactly(DAY);
        assertThat(hub.open("controlcore:home").elements())
                .filteredOn(CardGrid.class::isInstance)
                .noneMatch(grid -> grid.id().equals("shortcut-editor"));
    }

    private HubView editor(PlayerInfo player) {
        platform.commands.run("cc-hub", player, Map.of());
        HubView hub = platform.controlPanel.lastContent.hub();
        CardGrid grid = hub.current().elements().stream()
                .filter(element -> element.id().equals("shortcut-editor"))
                .map(CardGrid.class::cast)
                .findFirst()
                .orElseThrow();
        press(hub, grid.cards().getFirst().id(), null);
        return hub;
    }

    private HubView opened(PlayerInfo player, String name) {
        HubView hub = editor(player);
        String card = only(hub, CardGrid.class).cards().stream()
                .filter(shown -> shown.title().fallbackText().equals(name))
                .findFirst()
                .orElseThrow()
                .id();
        press(hub, card, null);
        return hub;
    }

    private static HubView.View press(HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        return hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                .orElseThrow();
    }

    private static List<String> cardTitles(HubView hub) {
        return hub.current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .map(card -> card.title().fallbackText())
                .toList();
    }

    private static List<Field> fields(HubView hub) {
        return hub.current().elements().stream()
                .filter(Field.class::isInstance)
                .map(Field.class::cast)
                .toList();
    }

    private static <T extends HubElement> T only(HubView hub, Class<T> type) {
        List<T> found = hub.current().elements().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .toList();
        assertThat(found).hasSize(1);
        return found.getFirst();
    }
}
