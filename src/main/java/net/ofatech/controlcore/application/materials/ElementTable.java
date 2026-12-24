package net.ofatech.controlcore.application.materials;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.text.Text;

/** The 118 elements from elements.tsv, which tools/read_elements.py writes with every value as its source has it. */
final class ElementTable {

    private static final String SOURCE = "Los Alamos National Laboratory";
    private static final Pattern VALUE = Pattern.compile(
            "(?<number>[0-9.]+)(?:(?<join>\\u2013| \\u00b1 )(?<other>[0-9.]+))?(?<unit> K| g/cm\\u00b3)?"
                    + "(?: at (?<conditions>STP))?(?<guess>, predicted|, extrapolated)?");

    private ElementTable() {}

    static List<Material> read() {
        try (BufferedReader file = new BufferedReader(new InputStreamReader(
                ElementTable.class.getResourceAsStream("elements.tsv"), StandardCharsets.UTF_8))) {
            return file.lines().skip(1).map(ElementTable::element).toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Material element(String line) {
        String[] cells = line.split("\t", -1);
        String key = cells[2].toLowerCase(Locale.ROOT);
        Material element = Material.element(
                "controlcore:" + key,
                Text.key("controlcore.material." + key, cells[2]),
                cells[1],
                Integer.parseInt(cells[0]));
        element = with(element, "controlcore:atomic-weight", cells[3], "");
        element = with(element, "controlcore:density", cells[4], cells[5]);
        element = with(element, "controlcore:melting-point", cells[6], "");
        return with(element, "controlcore:boiling-point", cells[7], "");
    }

    private static Material with(Material element, String kind, String written, String realUnit) {
        return written.isEmpty() ? element : element.withValue(kind, value(written, realUnit));
    }

    private static MaterialValue value(String written, String realUnit) {
        Matcher parts = VALUE.matcher(written);
        if (!parts.matches()) {
            throw new DomainException("elements.tsv has a value that cannot be read: " + written);
        }
        BigDecimal low = new BigDecimal(parts.group("number"));
        BigDecimal high = low;
        if (parts.group("other") != null) {
            BigDecimal other = new BigDecimal(parts.group("other"));
            boolean around = parts.group("join").contains("\u00b1");
            high = around ? low.add(other) : other;
            low = around ? low.subtract(other) : low;
        }
        boolean gramsPerLitre = realUnit.equals("g/L");
        int places = gramsPerLitre ? 3 : 0;
        return new MaterialValue(
                low.movePointLeft(places).doubleValue(),
                high.movePointLeft(places).doubleValue(),
                parts.group("guess") == null ? Basis.UNSTATED : Basis.PREDICTED,
                SOURCE,
                Optional.ofNullable(parts.group("conditions")).orElse(""),
                gramsPerLitre
                        ? Optional.of(parts.group("number") + parts.group("unit") + " (meant as g/L)")
                        : Optional.empty());
    }
}
