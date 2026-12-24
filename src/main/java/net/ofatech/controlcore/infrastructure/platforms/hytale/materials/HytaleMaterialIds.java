package net.ofatech.controlcore.infrastructure.platforms.hytale.materials;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.ofatech.controlcore.domain.model.material.MaterialForm;

/** Hytale 0.8.3's names for its bars, ores, water and lava. Uses no Hytale class, so tests can read it. */
public final class HytaleMaterialIds {

    private static final List<String> WITH_ORE = List.of(
            "Adamantite", "Cobalt", "Copper", "Gold", "Iron", "Mithril", "Onyxium", "Prisma", "Silver", "Thorium");

    private HytaleMaterialIds() {}

    public static Map<String, MaterialForm> items() {
        Map<String, MaterialForm> items = new TreeMap<>();
        for (String metal : WITH_ORE) {
            items.put("Ore_" + metal, form(metal, "ore"));
            items.put("Ingredient_Bar_" + metal, form(metal, "bar"));
        }
        items.put("Ingredient_Bar_Bronze", form("Bronze", "bar"));
        return items;
    }

    public static Map<String, String> liquids() {
        return Map.of(
                "Water", "controlcore:water",
                "Water_Source", "controlcore:water",
                "Water_Finite", "controlcore:water",
                "Water_NoRegen", "controlcore:water",
                "Water_Source_NoRegen", "controlcore:water",
                "Lava", "controlcore:lava",
                "Lava_Source", "controlcore:lava");
    }

    private static MaterialForm form(String metal, String form) {
        return new MaterialForm("controlcore:" + metal.toLowerCase(Locale.ROOT), form);
    }
}
