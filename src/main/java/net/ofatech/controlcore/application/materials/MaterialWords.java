package net.ofatech.controlcore.application.materials;

import java.math.BigDecimal;
import java.math.MathContext;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;

/** Says materials and their values in one viewer's language, the same way on the page and in chat. */
public final class MaterialWords {

    // shortcut: no pages, the rest is found by searching; add pages if admins ask to browse.
    public static final int MOST = 30;

    private static final MathContext ON_SCREEN = new MathContext(5);

    private final MaterialService materials;
    private final Translator tr;

    public MaterialWords(MaterialService materials, Translator tr) {
        this.materials = materials;
        this.tr = tr;
    }

    /** The materials with this text in their name or id, or as their symbol. */
    public List<Material> find(String text) {
        String wanted = text.strip().toLowerCase(Locale.ROOT);
        return materials.all().stream()
                .filter(material -> material.id().contains(wanted)
                        || name(material).toLowerCase(Locale.ROOT).contains(wanted)
                        || material.element()
                                .filter(element -> element.symbol().equalsIgnoreCase(wanted))
                                .isPresent())
                .toList();
    }

    /** What to say when only the first {@link #MOST} are shown. */
    public static Text more(int found) {
        return Text.key("controlcore.materials.more", "Showing {shown} of {found}. Search to find the others.")
                .with("shown", MOST, "found", found);
    }

    /** One value in one line; empty if the material or the kind is not on the list. */
    String line(String materialId, String kindId) {
        return materials
                .find(materialId)
                .flatMap(material -> materials.kinds().stream()
                        .filter(kind -> kind.id().equalsIgnoreCase(kindId.strip()))
                        .findFirst()
                        .map(kind -> name(material) + ", " + tr.translate(kind.name()) + ": " + value(material, kind)))
                .orElse("");
    }

    public String name(Material material) {
        return tr.translate(material.name());
    }

    public String type(Material.Type type) {
        return tr.translate(
                switch (type) {
                    case ELEMENT -> Text.key("controlcore.materials.type.element", "Element");
                    case MIXTURE -> Text.key("controlcore.materials.type.mixture", "Mixture");
                    case COMPOUND -> Text.key("controlcore.materials.type.compound", "Compound");
                    case FANTASY -> Text.key("controlcore.materials.type.fantasy", "Only in the game");
                });
    }

    public String madeOf(Material material) {
        return material.madeOf().stream()
                .map(part -> materials.find(part.materialId()).map(this::name).orElse(part.materialId())
                        + part.share()
                                .map(share -> " " + number(share * 100) + "%")
                                .orElse(""))
                .collect(Collectors.joining(", "));
    }

    public String value(Material material, ValueKind kind) {
        MaterialValue value = material.values().get(kind.id());
        if (value == null) {
            return tr.translate(Text.key("controlcore.materials.unknown", "unknown"));
        }
        String number =
                value.low() == value.high() ? number(value.low()) : number(value.low()) + " - " + number(value.high());
        List<String> notes = new ArrayList<>();
        if (!value.conditions().isBlank()) {
            notes.add(value.conditions());
        }
        basis(value.basis()).ifPresent(basis -> notes.add(tr.translate(basis)));
        value.original()
                .ifPresent(original ->
                        notes.add(tr.translate(Text.key("controlcore.materials.corrected", "corrected from {original}")
                                .with("original", original))));
        if (!value.source().isBlank()) {
            notes.add(value.source());
        }
        String shown = (number + " " + kind.unit()).strip();
        return notes.isEmpty() ? shown : shown + " (" + String.join("; ", notes) + ")";
    }

    private static Optional<Text> basis(Basis basis) {
        return switch (basis) {
            case MEASURED -> Optional.of(Text.key("controlcore.materials.basis.measured", "measured"));
            case PREDICTED -> Optional.of(Text.key("controlcore.materials.basis.predicted", "predicted"));
            case SERVER -> Optional.of(Text.key("controlcore.materials.basis.server", "set on this server"));
            case UNSTATED -> Optional.empty();
        };
    }

    // Only here: the table and the API keep every digit.
    private static String number(double number) {
        return BigDecimal.valueOf(number).round(ON_SCREEN).stripTrailingZeros().toPlainString();
    }
}
