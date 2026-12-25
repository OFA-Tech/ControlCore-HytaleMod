package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Dropdown;
import net.ofatech.controlcore.domain.model.hub.HubElement.Fact;
import net.ofatech.controlcore.domain.model.hub.HubElement.Field;
import net.ofatech.controlcore.domain.model.hub.HubElement.Paragraph;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaterialsPageRuntimeTest extends RuntimeTestBase {

    private static final String PAGE = "controlcore:materials";
    private static final String IRON = "controlcore:iron";
    private static final String DENSITY = "controlcore:density";

    private PlayerInfo admin;
    private PlayerInfo guest;
    private MaterialsApi materials;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(),
                net.ofatech.controlcore.fakes.FakePlatform.andActionNodes(List.of(
                        "admin",
                        "settings",
                        "announcements",
                        "backups",
                        "bans",
                        "players",
                        "restart",
                        "maintenance",
                        "history",
                        "history.rollback",
                        "snapshots")));
        materials = ControlCoreApi.get().materials();
    }

    @Test
    void everyoneHasItInTheMenu() {
        open(admin);
        assertThat(tabs()).contains(ControlPanelTab.MATERIALS);
        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.MATERIALS);

        HubView hub = open(guest);
        assertThat(tabs()).contains(ControlPanelTab.MATERIALS);
        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.MATERIALS);
        assertThat(hub.current().pageId()).isEqualTo(PAGE);
        assertThat(cards(hub)).isNotEmpty();
    }

    @Test
    void aModsPageCanSendAPlayerToIt() {
        ControlCoreApi.get()
                .hub()
                .pages()
                .register(
                        "mymod",
                        0,
                        HubPage.of(
                                        "mymod:machines",
                                        Text.of("Machines"),
                                        who -> List.of(Buttons.of("row", HubButton.of("go", Text.of("Materials")))))
                                .onClick(click -> HubReply.none().opening(PAGE)));
        assertThat(platform.commands
                        .run("cc-hub", guest, Map.of("page", "mymod:machines"))
                        .isSuccess())
                .isTrue();

        HubView.View now = press(platform.controlPanel.lastContent.hub(), "go", null);

        assertThat(now.pageId()).isEqualTo(PAGE);
    }

    @Test
    void aLongListIsCutAndSaysSo() {
        HubView hub = open(guest);

        assertThat(cards(hub)).hasSize(30);
        assertThat(all(hub, Paragraph.class))
                .extracting(line -> words(line.text()))
                .containsExactly("Showing 30 of 125. Search to find the others.");
    }

    @Test
    void searchFindsANameASymbolAndAnIdAndStaysAfterACardWasOpened() {
        HubView hub = open(guest);

        press(hub, "search", "IRON");
        assertThat(cards(hub)).containsExactly(IRON);
        press(hub, "search", "fe");
        assertThat(cards(hub)).contains(IRON);
        press(hub, "search", "controlcore:iron");
        press(hub, IRON, null);
        hub.back();

        assertThat(cards(hub)).containsExactly(IRON);
        press(hub, "search", "nothing like this");
        assertThat(cards(hub)).isEmpty();
        press(hub, "search", "");
        assertThat(cards(hub)).hasSize(30);
    }

    @Test
    void theListCanShowOneSort() {
        HubView hub = open(guest);

        press(hub, "type", "FANTASY");

        assertThat(cards(hub))
                .containsExactlyInAnyOrder(
                        "controlcore:adamantite", "controlcore:mithril", "controlcore:onyxium", "controlcore:prisma");
    }

    @Test
    void aValueSaysItsUnitItsSourceAndWhatWasCorrected() {
        HubView hub = opened(guest, "controlcore:oxygen");

        assertThat(fact(hub, "value:controlcore:oxygen/" + DENSITY))
                .contains("g/cm³")
                .contains("Los Alamos National Laboratory")
                .contains("corrected from")
                .contains("g/L");
    }

    @Test
    void aLiquidIdIsShownAsItWasWritten() {
        assertThat(fact(opened(guest, "controlcore:water"), "liquids:controlcore:water"))
                .contains("Water_Source");
    }

    @Test
    void anUnknownValueSaysSoAndIsNever0() {
        HubView hub = opened(guest, "controlcore:mithril");

        assertThat(fact(hub, "value:controlcore:mithril/" + DENSITY)).isEqualTo("unknown");
    }

    @Test
    void aPredictedValueSaysSo() {
        assertThat(fact(opened(guest, "controlcore:oganesson"), "value:controlcore:oganesson/" + DENSITY))
                .contains("predicted");
    }

    @Test
    void onlyAdminsGetTheControls() {
        HubView hub = opened(guest, IRON);
        assertThat(all(hub, Field.class)).isEmpty();
        assertThat(all(hub, Dropdown.class)).isEmpty();
        assertThat(all(hub, Buttons.class)).isEmpty();
        assertThat(fact(hub, "items:" + IRON + "/bar")).contains("Ingredient_Bar_Iron");

        assertThat(all(opened(admin, IRON), Field.class)).isNotEmpty();
    }

    @Test
    void aPlayerWhoPressesAHiddenControlChangesNothing() {
        materials.addItem("mymod", 0, "MyMod_Iron_Bar", IRON, "bar");
        double before = materials.value(IRON, DENSITY).orElseThrow().low();
        HubView hub = opened(guest, IRON);

        press(hub, "set:" + IRON + "/" + DENSITY, "9.5");
        press(hub, "reset:" + IRON + "/" + DENSITY, null);
        press(hub, "item:" + IRON + "/bar", "MyMod_Iron_Bar");

        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(before);
        assertThat(materials.preferredItem(IRON, "bar")).contains("Ingredient_Bar_Iron");
        assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.MATERIAL), "", 5))
                .isEmpty();
    }

    @Test
    void anAdminSetsAValueAndTakesItBack() {
        double before = materials.value(IRON, DENSITY).orElseThrow().low();
        HubView hub = opened(admin, IRON);

        // The panel wraps every click like this, and History takes the name from it.
        ChangeContext.fromPanel(admin.id(), admin.name(), () -> press(hub, "set:" + IRON + "/" + DENSITY, "9.5"));
        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(9.5);
        assertThat(fact(hub, "value:" + IRON + "/" + DENSITY)).contains("9.5").contains("set on this server");
        assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.MATERIAL), "", 5))
                .singleElement()
                .satisfies(change -> assertThat(change.toString()).contains("Admin"));

        press(hub, "reset:" + IRON + "/" + DENSITY, null);
        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(before);
    }

    @Test
    void aWrongNumberIsRefusedWithAMessage() {
        double before = materials.value(IRON, DENSITY).orElseThrow().low();
        HubView hub = opened(admin, IRON);

        for (String wrong : List.of("heavy", "0", "-1", "NaN", "")) {
            assertThat(press(hub, "set:" + IRON + "/" + DENSITY, wrong).notice())
                    .as(wrong)
                    .isEqualTo("Write a number above 0.");
        }

        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(before);
    }

    @Test
    void anAdminChoosesTheItemMachinesMake() {
        materials.addItem("mymod", 0, "MyMod_Iron_Bar", IRON, "bar");
        HubView hub = opened(admin, IRON);

        press(hub, "item:" + IRON + "/bar", "MyMod_Iron_Bar");
        assertThat(materials.preferredItem(IRON, "bar")).contains("MyMod_Iron_Bar");

        press(hub, "item:" + IRON + "/bar", "default");
        assertThat(materials.preferredItem(IRON, "bar")).contains("Ingredient_Bar_Iron");
    }

    @Test
    void anAdminWhoLosesTheRightChangesNothing() {
        double before = materials.value(IRON, DENSITY).orElseThrow().low();
        HubView hub = opened(admin, IRON);
        platform.deniedNodesFor.put(admin.id(), platform.deniedNodesFor.get(guest.id()));

        press(hub, "set:" + IRON + "/" + DENSITY, "9.5");

        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(before);
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", PAGE)).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private HubView opened(PlayerInfo player, String material) {
        HubView hub = open(player);
        press(hub, "search", material);
        press(hub, material, null);
        return hub;
    }

    private List<ControlPanelTab> tabs() {
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent);
    }

    private static HubView.View press(HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        return hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                .orElseThrow();
    }

    private static List<String> cards(HubView hub) {
        return all(hub, CardGrid.class).stream()
                .flatMap(grid -> grid.cards().stream())
                .map(HubElement.Card::id)
                .toList();
    }

    private String fact(HubView hub, String id) {
        return all(hub, Fact.class).stream()
                .filter(fact -> fact.id().equals(id))
                .map(fact -> words(fact.value()))
                .findFirst()
                .orElseThrow();
    }

    private String words(Text text) {
        return platform.controlPanel.lastContent.translator().translate(text);
    }

    private static <T extends HubElement> List<T> all(HubView hub, Class<T> type) {
        return hub.current().elements().stream()
                .filter(type::isInstance)
                .map(type::cast)
                .toList();
    }
}
