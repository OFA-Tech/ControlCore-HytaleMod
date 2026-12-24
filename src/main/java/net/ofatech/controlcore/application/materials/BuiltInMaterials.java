package net.ofatech.controlcore.application.materials;

import java.util.List;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.Material.Part;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.text.Text;

/** The elements and what Hytale itself has. A value stays unknown until a source we may use gives it. */
final class BuiltInMaterials {

    private BuiltInMaterials() {}

    static List<ValueKind> kinds() {
        return List.of(
                new ValueKind(
                        "controlcore:atomic-weight",
                        Text.key("controlcore.materials.kind.atomic_weight", "Atomic weight"),
                        "u"),
                new ValueKind(
                        "controlcore:density", Text.key("controlcore.materials.kind.density", "Density"), "g/cm³"),
                new ValueKind(
                        "controlcore:melting-point",
                        Text.key("controlcore.materials.kind.melting_point", "Melting point"),
                        "K"),
                new ValueKind(
                        "controlcore:boiling-point",
                        Text.key("controlcore.materials.kind.boiling_point", "Boiling point"),
                        "K"));
    }

    static List<Material> materials() {
        return Stream.concat(ElementTable.read().stream(), others().stream()).toList();
    }

    private static List<Material> others() {
        return List.of(
                Material.compound("controlcore:water", Text.key("controlcore.material.water", "Water")),
                Material.mixture("controlcore:lava", Text.key("controlcore.material.lava", "Lava"), List.of()),
                Material.mixture(
                        "controlcore:bronze",
                        Text.key("controlcore.material.bronze", "Bronze"),
                        List.of(Part.of("controlcore:copper"), Part.of("controlcore:tin"))),
                Material.fantasy("controlcore:adamantite", Text.key("controlcore.material.adamantite", "Adamantite")),
                Material.fantasy("controlcore:mithril", Text.key("controlcore.material.mithril", "Mithril")),
                Material.fantasy("controlcore:onyxium", Text.key("controlcore.material.onyxium", "Onyxium")),
                Material.fantasy("controlcore:prisma", Text.key("controlcore.material.prisma", "Prisma")));
    }
}
