package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class MaterialCommandsRuntimeTest extends RuntimeTestBase {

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
        platform.deniedNodesFor.put(guest.id(), List.of("settings", "admin"));
        materials = ControlCoreApi.get().materials();
    }

    @Test
    void everyoneCanSearchAndReadAMaterial() {
        assertThat(text("cc-materials", guest, Map.of("search", "iron"))).isEqualTo("- Iron (controlcore:iron)");
        assertThat(text("cc-materials", guest, Map.of()))
                .contains("Showing 30 of 125")
                .doesNotContain("controlcore:zinc");
        assertThat(text("cc-materials", guest, Map.of("search", "no such thing")))
                .isEqualTo("No material fits.");

        assertThat(text("cc-material", guest, Map.of("id", "ControlCore:Iron")))
                .contains("Iron")
                .contains("Density (controlcore:density): ")
                .contains("bar: Ingredient_Bar_Iron");
        assertThat(text("cc-material", guest, Map.of("id", "controlcore:mithril")))
                .contains("Density (controlcore:density): unknown");
        assertThat(run("cc-material", guest, Map.of("id", "nothing")).error().code())
                .isEqualTo("Materials.Unknown");
    }

    @Test
    void aLiquidIdIsShownAsItWasWritten() {
        materials.addLiquid("mymod", 0, " MyMod_Holy_Water ", "ControlCore:Water");

        assertThat(text("cc-material", guest, Map.of("id", "controlcore:water")))
                .contains("Water_Source")
                .contains("MyMod_Holy_Water");
        assertThat(materials.ofLiquid("mymod_holy_water")).contains("controlcore:water");
    }

    @Test
    void anAdminSetsAValueAndTakesItBack() {
        double before = materials.value(IRON, DENSITY).orElseThrow().low();

        assertThat(text("cc-material-set", admin, Map.of("id", IRON, "value", DENSITY, "number", 9.5)))
                .contains("9.5 g/cm³");
        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(9.5);

        text("cc-material-reset", admin, Map.of("id", IRON, "value", DENSITY));
        assertThat(materials.value(IRON, DENSITY).orElseThrow().low()).isEqualTo(before);
    }

    @Test
    void anAdminChoosesTheItemMachinesMakeAndTakesItBack() {
        materials.addItem("mymod", 0, "MyMod_Iron_Bar", IRON, "bar");

        text("cc-material-item", admin, Map.of("id", IRON, "form", "bar", "item", "MyMod_Iron_Bar"));
        assertThat(materials.preferredItem(IRON, "bar")).contains("MyMod_Iron_Bar");

        text("cc-material-item-reset", admin, Map.of("id", IRON, "form", "bar"));
        assertThat(materials.preferredItem(IRON, "bar")).contains("Ingredient_Bar_Iron");
    }

    @Test
    void othersCannotChangeAnything() {
        List<Result<Reply>> refused = List.of(
                run("cc-material-set", guest, Map.of("id", IRON, "value", DENSITY, "number", 9.5)),
                run("cc-material-reset", guest, Map.of("id", IRON, "value", DENSITY)),
                run("cc-material-item", guest, Map.of("id", IRON, "form", "bar", "item", "Ingredient_Bar_Iron")),
                run("cc-material-item-reset", guest, Map.of("id", IRON, "form", "bar")));

        assertThat(refused)
                .allSatisfy(result -> assertThat(result.error().code()).isEqualTo("Materials.Forbidden"));
    }

    private Result<Reply> run(String command, PlayerInfo player, Map<String, Object> args) {
        return platform.commands.run(command, player, args);
    }

    private String text(String command, PlayerInfo player, Map<String, Object> args) {
        Result<Reply> result = run(command, player, args);
        assertThat(result.isSuccess()).as(command).isTrue();
        return result.value().text().orElseThrow();
    }
}
