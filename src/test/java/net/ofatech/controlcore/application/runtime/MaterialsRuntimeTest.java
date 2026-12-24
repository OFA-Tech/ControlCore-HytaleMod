package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.domain.event.MaterialChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.Material.Part;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaterialsRuntimeTest extends RuntimeTestBase {

    private static final String WATER = "controlcore:water";
    private static final String DENSITY = "controlcore:density";
    private static final String DIESEL = "technicalcore:diesel";
    private static final MaterialValue OWN = MaterialValue.of(0.85, "TechnicalCore");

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
    void theListStartsWithTheMaterialsHytaleHasAndFourKindsOfValue() {
        assertThat(materials.all())
                .extracting(Material::id)
                .contains(
                        WATER,
                        "controlcore:lava",
                        "controlcore:bronze",
                        "controlcore:adamantite",
                        "controlcore:mithril",
                        "controlcore:onyxium",
                        "controlcore:prisma");
        assertThat(materials.kinds())
                .extracting(ValueKind::id)
                .containsExactly(
                        "controlcore:atomic-weight", "controlcore:boiling-point", DENSITY, "controlcore:melting-point");
        assertThat(materials.find(" ControlCore:Water ").orElseThrow().id()).isEqualTo(WATER);
    }

    @Test
    void anUnknownValueIsEmptyAndNeverZero() {
        assertThat(materials.value(WATER, DENSITY)).isEmpty();
        assertThat(materials.find(WATER).orElseThrow().values()).isEmpty();
        assertThat(materials.value("controlcore:nothing", DENSITY)).isEmpty();
        assertThat(materials.value("not an id", DENSITY)).isEmpty();
        assertThat(materials.find("not an id")).isEmpty();
        assertThatThrownBy(() -> MaterialValue.of(0, "nobody")).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> MaterialValue.of(Double.NaN, "nobody")).isInstanceOf(DomainException.class);
    }

    @Test
    void anAdminBeatsAnAddonAndAnAddonBeatsTheMaterialInEveryOrder() {
        List<Supplier<Object>> steps = List.of(
                () -> addDiesel(DIESEL),
                () -> materials.changeValue("addon-b", 0, DIESEL, DENSITY, MaterialValue.of(2, "b")),
                () -> materials.changeValue("addon-a", 0, DIESEL, DENSITY, MaterialValue.of(1, "a")));
        for (List<Integer> order : List.of(
                List.of(0, 1, 2),
                List.of(0, 2, 1),
                List.of(1, 0, 2),
                List.of(1, 2, 0),
                List.of(2, 0, 1),
                List.of(2, 1, 0))) {
            List<Subscription> added = new ArrayList<>();
            order.forEach(step -> added.add((Subscription) steps.get(step).get()));

            assertThat(number(DIESEL)).as("%s", order).isEqualTo(1);
            assertThat(materials.setValue(DIESEL, DENSITY, 3).isSuccess()).isTrue();
            assertThat(number(DIESEL)).as("%s", order).isEqualTo(3);
            assertThat(materials.resetValue(DIESEL, DENSITY).isSuccess()).isTrue();
            assertThat(number(DIESEL)).as("%s", order).isEqualTo(1);
            added.forEach(Subscription::close);
        }
    }

    @Test
    void anAddonThatLeavesGivesTheOldValueBack() {
        addDiesel(DIESEL);
        Subscription change = materials.changeValue("addon", 0, DIESEL, DENSITY, MaterialValue.of(1, "a"));

        change.close();

        assertThat(materials.value(DIESEL, DENSITY)).contains(OWN);
    }

    @Test
    void theListAndASingleValueAgreeAndAnAdminsValueSaysSo() {
        addDiesel(DIESEL);
        materials.setValue(DIESEL, DENSITY, 0.9);

        MaterialValue value = materials.value(DIESEL, DENSITY).orElseThrow();
        assertThat(value.basis()).isEqualTo(Basis.SERVER);
        assertThat(materials.find(DIESEL).orElseThrow().values()).containsEntry(DENSITY, value);
        assertThat(materials.all())
                .filteredOn(material -> material.id().equals(DIESEL))
                .singleElement()
                .satisfies(material -> assertThat(material.values()).containsEntry(DENSITY, value));
    }

    @Test
    void anAdminsValueWaitsForAMaterialWhoseModIsMissing() {
        Subscription diesel = addDiesel(DIESEL);
        materials.setValue(DIESEL, DENSITY, 0.9);

        diesel.close();
        assertThat(materials.value(DIESEL, DENSITY)).isEmpty();

        addDiesel(DIESEL);
        assertThat(number(DIESEL)).isEqualTo(0.9);
    }

    @Test
    void anAdminsValueIsThereAfterARestart() {
        materials.setValue(WATER, DENSITY, 0.9);

        restart();

        assertThat(number(WATER)).isEqualTo(0.9);
    }

    @Test
    void aFileWithAMistakeIsNotWrittenOver() throws IOException {
        materials.setValue(WATER, DENSITY, 0.9);
        String broken = Files.readString(platform.materialFile).replace("0.9", "-0.9");
        Files.writeString(platform.materialFile, broken);

        restart();

        assertThat(materials.value(WATER, DENSITY)).isEmpty();
        assertThat(materials.setValue(WATER, DENSITY, 1).error().code()).isEqualTo("Materials.Unreadable");
        assertThat(Files.readString(platform.materialFile)).isEqualTo(broken);
    }

    @Test
    void aFileFromANewerVersionIsNotWrittenOver() throws IOException {
        materials.setValue(WATER, DENSITY, 0.9);
        String newer = Files.readString(platform.materialFile).replace("\"saveVersion\": 1", "\"saveVersion\": 9");
        assertThat(newer).contains("9,");
        Files.writeString(platform.materialFile, newer);

        restart();

        assertThat(materials.setValue(WATER, DENSITY, 1).error().code()).isEqualTo("Saves.Protected");
        assertThat(materials.value(WATER, DENSITY)).isEmpty();
        assertThat(Files.readString(platform.materialFile)).isEqualTo(newer);
    }

    @Test
    void onlyAdminsChangeValuesThroughTheApiToo() {
        MaterialsApi asGuest = materials.actingFor(guest.id());
        materials.setValue(WATER, DENSITY, 0.9);

        assertThat(asGuest.setValue(WATER, DENSITY, 5).error().code()).isEqualTo("Materials.Forbidden");
        assertThat(asGuest.resetValue(WATER, DENSITY).error().code()).isEqualTo("Materials.Forbidden");
        assertThat(asGuest.value(WATER, DENSITY)).as("everyone may look").isPresent();
        assertThat(number(WATER)).isEqualTo(0.9);
        assertThat(changes()).hasSize(1);
    }

    @Test
    void changesAreInHistoryUnderTheAdminAndCanBeUndone() {
        materials.actingFor(admin.id()).setValue(WATER, DENSITY, 0.9);
        materials.actingFor(admin.id()).setValue(WATER, DENSITY, 1.1);
        materials.actingFor(admin.id()).setValue(WATER, DENSITY, 1.1);

        List<HistoryApi.Change> changes = changes();
        assertThat(changes).as("the same number again is no change").hasSize(2);
        assertThat(changes).allSatisfy(change -> {
            assertThat(change.actor()).contains(admin.id());
            assertThat(change.what()).isEqualTo("Water: Density");
        });
        assertThat(changes.getFirst().after()).isEqualTo("1.1 g/cm³");
        assertThat(changes.getLast().before()).isEqualTo("(default)");

        HistoryApi history = ControlCoreApi.get().history();
        assertThat(history.rollback(changes.getFirst().id()).isSuccess()).isTrue();
        assertThat(number(WATER)).isEqualTo(0.9);
        assertThat(history.rollback(changes.getLast().id()).isSuccess()).isTrue();
        assertThat(materials.value(WATER, DENSITY)).isEmpty();
    }

    @Test
    void aChangeThatMakesNoSenseIsRefused() {
        assertThat(materials.setValue("controlcore:nothing", DENSITY, 1).error().code())
                .isEqualTo("Materials.Unknown");
        assertThat(materials.setValue(WATER, "controlcore:nothing", 1).error().code())
                .isEqualTo("Materials.UnknownKind");
        for (double number : new double[] {0, -1, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertThat(materials.setValue(WATER, DENSITY, number).error().code())
                    .isEqualTo("Materials.BadNumber");
        }
        assertThat(changes()).isEmpty();
    }

    @Test
    void everyChangeIsAnnounced() {
        List<MaterialChanged> heard = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(MaterialChanged.class, heard::add);

        materials.setValue(WATER, DENSITY, 0.9);
        materials.resetValue(WATER, DENSITY);
        Subscription change = materials.changeValue("addon", 0, WATER, DENSITY, MaterialValue.of(1, "a"));
        change.close();

        assertThat(heard).hasSize(4).containsOnly(new MaterialChanged(WATER));
    }

    @Test
    void twoModsWithTheSameMaterialAreAClash() {
        materials.add("mod-b", 0, Material.compound(DIESEL, Text.of("B")));
        materials.add("mod-a", 0, Material.compound(DIESEL, Text.of("A")));

        assertThat(materials.find(DIESEL).orElseThrow().name().fallbackText()).isEqualTo("A");
        assertThat(ControlCoreApi.get().clashes().list())
                .singleElement()
                .satisfies(clash -> assertThat(clash.entryId()).isEqualTo(DIESEL));
    }

    @Test
    void aModCanAddItsOwnKindOfValue() {
        String heat = "technicalcore:heating-value";
        materials.addKind("technicalcore", 0, new ValueKind(heat, Text.of("Heating value"), "MJ/kg"));
        materials.add(
                "technicalcore",
                0,
                Material.mixture(DIESEL, Text.of("Diesel"), List.of(Part.of(WATER, 0.5)))
                        .withValue(heat, MaterialValue.range(42, 46, "TechnicalCore")));

        MaterialValue value = materials.value(DIESEL, heat).orElseThrow();
        assertThat(value.low()).isEqualTo(42);
        assertThat(value.high()).isEqualTo(46);
    }

    private Subscription addDiesel(String id) {
        return materials.add(
                "technicalcore", 0, Material.compound(id, Text.of("Diesel")).withValue(DENSITY, OWN));
    }

    private double number(String material) {
        return materials.value(material, DENSITY).orElseThrow().low();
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
