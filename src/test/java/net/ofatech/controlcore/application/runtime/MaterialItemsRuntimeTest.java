package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.domain.event.MaterialChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaterialItemsRuntimeTest extends RuntimeTestBase {

    private static final String IRON = "controlcore:iron";
    private static final String GOLD = "controlcore:gold";
    private static final String HYTALE_BAR = "Ingredient_Bar_Iron";

    private PlayerInfo admin;
    private PlayerInfo guest;
    private MaterialsApi materials;
    private ModRuntime next;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), List.of("settings", "admin"));
        materials = ControlCoreApi.get().materials();
    }

    @AfterEach
    void stopTheSecond() {
        if (next != null) {
            next.shutdown();
        }
    }

    @Test
    void hytalesItemsAndLiquidsAreOnTheList() {
        assertThat(materials.ofItem(HYTALE_BAR)).contains(new MaterialForm(IRON, "bar"));
        assertThat(materials.items(IRON, "bar")).containsExactly(HYTALE_BAR);
        assertThat(materials.ofLiquid("Water_Source")).contains("controlcore:water");
        assertThat(materials.ofItem("Ingredient_Stick")).isEmpty();
        assertThat(materials.ofLiquid("Slime")).isEmpty();
        assertThat(materials.items(IRON, "dust")).isEmpty();
        assertThat(materials.preferredItem(IRON, "dust")).isEmpty();
    }

    @Test
    void anItemIdIsGivenBackAsItWasWritten() {
        materials.addItem("mymod", 0, "MyMod_Iron_Dust", " ControlCore:Iron ", "Dust");

        assertThat(materials.items(IRON, "dust")).containsExactly("MyMod_Iron_Dust");
        assertThat(materials.ofItem("MyMod_Iron_Dust")).contains(new MaterialForm(IRON, "dust"));
    }

    @Test
    void twoModsThatLinkOneItemToDifferentMaterialsAreAClashWithTheSameWinnerInBothOrders() {
        for (List<String> order : List.of(List.of("mod-a", "mod-b"), List.of("mod-b", "mod-a"))) {
            List<Subscription> added = new ArrayList<>();
            for (String mod : order) {
                added.add(materials.addItem(mod, 0, "Odd_Bar", mod.equals("mod-a") ? IRON : GOLD, "bar"));
            }

            assertThat(materials.ofItem("Odd_Bar")).as("%s", order).contains(new MaterialForm(IRON, "bar"));
            assertThat(materials.items(GOLD, "bar")).as("%s", order).doesNotContain("Odd_Bar");
            assertThat(ControlCoreApi.get().clashes().list())
                    .as("%s", order)
                    .singleElement()
                    .satisfies(clash -> assertThat(clash.entryId()).isEqualTo("odd_bar"));
            added.forEach(Subscription::close);
        }
    }

    @Test
    void theHigherPriorityWinsAnItemAndLeavingGivesItBack() {
        Subscription mine = materials.addItem("zmod", 5, HYTALE_BAR, GOLD, "bar");
        assertThat(materials.ofItem(HYTALE_BAR)).contains(new MaterialForm(GOLD, "bar"));

        mine.close();

        assertThat(materials.ofItem(HYTALE_BAR)).contains(new MaterialForm(IRON, "bar"));
    }

    @Test
    void machinesMakeHytalesItemFirstAndThenTheFirstModsInEveryOrder() {
        materials.addItem("a-mod", 9, "A_Iron_Bar", IRON, "bar");
        assertThat(materials.preferredItem(IRON, "bar")).contains(HYTALE_BAR);

        for (List<String> order : List.of(List.of("mod-a", "mod-b"), List.of("mod-b", "mod-a"))) {
            List<Subscription> added = new ArrayList<>();
            order.forEach(mod -> added.add(materials.addItem(mod, 0, mod + "_Dust", IRON, "dust")));

            assertThat(materials.preferredItem(IRON, "dust")).as("%s", order).contains("mod-a_Dust");
            assertThat(materials.items(IRON, "dust")).as("%s", order).containsExactly("mod-a_Dust", "mod-b_Dust");
            added.forEach(Subscription::close);
        }
    }

    @Test
    void anAdminsChoiceWinsFallsBackWhenItIsGoneAndIsKept() {
        Subscription other = materials.addItem("mymod", 0, "My_Iron_Bar", IRON, "bar");
        assertThat(materials.setPreferredItem(IRON, "bar", "My_Iron_Bar").isSuccess())
                .isTrue();
        assertThat(materials.preferredItem(IRON, "bar")).contains("My_Iron_Bar");

        other.close();
        assertThat(materials.preferredItem(IRON, "bar")).contains(HYTALE_BAR);

        restart();
        materials.addItem("mymod", 0, "My_Iron_Bar", IRON, "bar");
        assertThat(materials.preferredItem(IRON, "bar")).contains("My_Iron_Bar");

        assertThat(materials.resetPreferredItem(IRON, "bar").isSuccess()).isTrue();
        assertThat(materials.preferredItem(IRON, "bar")).contains(HYTALE_BAR);
    }

    @Test
    void aChosenItemAndAValueDoNotOverwriteEachOther() {
        materials.addItem("mymod", 0, "My_Iron_Bar", IRON, "bar");
        materials.setPreferredItem(IRON, "bar", "My_Iron_Bar");
        materials.setValue(IRON, "controlcore:density", 8);

        restart();
        materials.addItem("mymod", 0, "My_Iron_Bar", IRON, "bar");

        assertThat(materials.preferredItem(IRON, "bar")).contains("My_Iron_Bar");
        assertThat(materials.value(IRON, "controlcore:density").orElseThrow().low())
                .isEqualTo(8);
    }

    @Test
    void onlyAnItemOfThatMaterialAndFormCanBeChosen() {
        assertThat(materials
                        .setPreferredItem(IRON, "bar", "Ingredient_Bar_Gold")
                        .error()
                        .code())
                .isEqualTo("Materials.NotThatItem");
        assertThat(materials.preferredItem(IRON, "bar")).contains(HYTALE_BAR);
        assertThat(changes()).isEmpty();
    }

    @Test
    void onlyAdminsChooseThroughTheApiTooAndHistoryNamesThem() {
        materials.addItem("mymod", 0, "My_Iron_Bar", IRON, "bar");
        MaterialsApi asGuest = materials.actingFor(guest.id());
        assertThat(asGuest.setPreferredItem(IRON, "bar", "My_Iron_Bar").error().code())
                .isEqualTo("Materials.Forbidden");
        assertThat(asGuest.resetPreferredItem(IRON, "bar").error().code()).isEqualTo("Materials.Forbidden");
        assertThat(changes()).isEmpty();

        materials.actingFor(admin.id()).setPreferredItem(IRON, "bar", "My_Iron_Bar");

        assertThat(changes()).singleElement().satisfies(change -> {
            assertThat(change.actor()).contains(admin.id());
            assertThat(change.after()).isEqualTo("My_Iron_Bar");
        });
        assertThat(ControlCoreApi.get()
                        .history()
                        .rollback(changes().getFirst().id())
                        .isSuccess())
                .isTrue();
        assertThat(materials.preferredItem(IRON, "bar")).contains(HYTALE_BAR);
    }

    @Test
    void aModCanLinkItsOwnLiquid() {
        Subscription link = materials.addLiquid("technicalcore", 0, "Diesel_Source", "technicalcore:diesel");
        assertThat(materials.ofLiquid("Diesel_Source")).contains("technicalcore:diesel");

        link.close();

        assertThat(materials.ofLiquid("Diesel_Source")).isEmpty();
    }

    @Test
    void everyLoadOfHytalesItemsTagsThemWithTheWinningMaterial() {
        materials.addItem("mymod", 0, "My_Iron_Dust", IRON, "dust");
        materials.addItem("mymod", 5, "Ingredient_Bar_Gold", IRON, "bar");
        platform.gameItems.known.addAll(List.of("My_Iron_Dust", "Ingredient_Stick"));

        for (int load = 0; load < 2; load++) {
            platform.gameItems.load();

            assertThat(platform.gameItems.marks)
                    .containsEntry(HYTALE_BAR, new MaterialForm(IRON, "bar"))
                    .containsEntry("My_Iron_Dust", new MaterialForm(IRON, "dust"))
                    .containsEntry("Ingredient_Bar_Gold", new MaterialForm(IRON, "bar"))
                    .doesNotContainKey("Ingredient_Stick");
        }
    }

    @Test
    void changesAreAnnouncedForBothMaterials() {
        List<String> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(MaterialChanged.class, event -> heard.add(event.materialId()));

        materials.addItem("mymod", 5, HYTALE_BAR, GOLD, "bar");

        assertThat(heard).containsExactlyInAnyOrder(IRON, GOLD);
    }

    @Test
    void aLinkThatMakesNoSenseIsRefused() {
        assertThatThrownBy(() -> materials.addItem("mymod", 0, " ", IRON, "bar"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> materials.addItem("mymod", 0, "Item", "iron bar", "bar"))
                .isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> materials.addItem("mymod", 0, "Item", IRON, "a/b"))
                .isInstanceOf(DomainException.class);
    }

    private static List<HistoryApi.Change> changes() {
        return ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.MATERIAL), "", 9);
    }

    private void restart() {
        runtime.shutdown();
        FakePlatform again = new FakePlatform();
        again.materialFile = platform.materialFile;
        next = new ModRuntime(again, RuntimeTestBase.class.getClassLoader());
        next.setup();
        next.start();
        materials = ControlCoreApi.get().materials();
    }
}
