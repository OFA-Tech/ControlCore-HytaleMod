package net.ofatech.controlcore.application.materials;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.infrastructure.i18n.BundledTranslations;
import org.junit.jupiter.api.Test;

class ElementTableTest {

    private static final String WEIGHT = "controlcore:atomic-weight";
    private static final String DENSITY = "controlcore:density";
    private static final String MELTING = "controlcore:melting-point";
    private static final String BOILING = "controlcore:boiling-point";

    private final List<Material> elements = ElementTable.read();
    private final Map<String, Material> bySymbol =
            elements.stream().collect(Collectors.toMap(ElementTableTest::symbol, Function.identity()));

    @Test
    void everyAtomicNumberIsThereOnce() {
        assertThat(elements)
                .extracting(element -> element.element().orElseThrow().number())
                .containsExactlyElementsOf(IntStream.rangeClosed(1, 118).boxed().toList());
        assertThat(bySymbol).hasSize(118);
        assertThat(elements).extracting(Material::id).doesNotHaveDuplicates().contains("controlcore:iron");
    }

    @Test
    void everyNumberNamesItsSourceAndMissingOnesStayUnknown() {
        assertThat(elements)
                .allSatisfy(element -> assertThat(element.values().values())
                        .allSatisfy(value -> assertThat(value.source()).isEqualTo("Los Alamos National Laboratory")));
        assertThat(count(WEIGHT)).isEqualTo(118);
        assertThat(count(DENSITY)).isEqualTo(118);
        assertThat(count(MELTING)).isEqualTo(110);
        assertThat(count(BOILING)).isEqualTo(106);
        assertThat(bySymbol.get("He").values()).doesNotContainKey(MELTING);
    }

    @Test
    void numbersAreKeptAsTheSourceWroteThem() {
        assertThat(value("Fe", DENSITY).low()).isEqualTo(7.874);
        assertThat(value("Fe", DENSITY).conditions()).isEqualTo("STP");
        assertThat(value("Fe", DENSITY).basis()).isEqualTo(Basis.UNSTATED);
        assertThat(value("Fe", WEIGHT).low()).isEqualTo(55.8452);
        assertThat(value("H", DENSITY).low()).isEqualTo(0.00008988);
        assertThat(value("In", MELTING).low()).isEqualTo(429.7485);
    }

    @Test
    void rangesAndPredictionsAreMarked() {
        assertRange(value("Sg", DENSITY), 23, 24);
        assertRange(value("Fl", DENSITY), 11.1, 11.7);
        assertRange(value("Cn", BOILING), 330, 350);
        assertRange(value("Lv", MELTING), 637, 780);
    }

    @Test
    void exactlyNineGasesAreCorrectedAndKeepTheOriginal() {
        List<Material> corrected = elements.stream()
                .filter(element -> element.values().values().stream()
                        .anyMatch(value -> value.original().isPresent()))
                .toList();

        assertThat(corrected)
                .extracting(ElementTableTest::symbol)
                .containsExactly("N", "O", "F", "Ne", "Cl", "Ar", "Kr", "Xe", "Rn");
        assertThat(corrected)
                .allSatisfy(gas -> assertThat(gas.values().get(DENSITY).high()).isLessThan(0.02));
        assertThat(value("N", DENSITY).low()).isEqualTo(0.0012506);
        assertThat(value("N", DENSITY).original()).contains("1.2506 g/cm\u00b3 (meant as g/L)");
    }

    @Test
    void onlyArsenicBoilsBelowItsMeltingPoint() {
        assertThat(elements)
                .filteredOn(element -> element.values().containsKey(MELTING)
                        && element.values().containsKey(BOILING)
                        && element.values().get(BOILING).high()
                                < element.values().get(MELTING).low())
                .extracting(ElementTableTest::symbol)
                .containsExactly("As");
    }

    @Test
    void everyBuiltInMaterialAndPartIsNamedInEveryLanguage() {
        List<Material> all = BuiltInMaterials.materials();
        List<String> ids = all.stream().map(Material::id).toList();
        BundledTranslations bundled = new BundledTranslations();

        assertThat(ids).hasSize(125).doesNotHaveDuplicates();
        for (String language : Texts.LANGUAGES) {
            assertThat(bundled.messages(language).keySet())
                    .as(language)
                    .containsAll(all.stream()
                            .map(material -> material.name().key().orElseThrow())
                            .toList());
        }
        assertThat(all).allSatisfy(material -> {
            assertThat(material.madeOf()).allSatisfy(part -> assertThat(ids).contains(part.materialId()));
            assertThat(bundled.messages(Texts.ENGLISH))
                    .containsEntry(
                            material.name().key().orElseThrow(), material.name().fallback());
        });
    }

    private static void assertRange(MaterialValue value, double low, double high) {
        assertThat(value.low()).isEqualTo(low);
        assertThat(value.high()).isEqualTo(high);
        assertThat(value.basis()).isEqualTo(Basis.PREDICTED);
    }

    private MaterialValue value(String symbol, String kind) {
        return bySymbol.get(symbol).values().get(kind);
    }

    private long count(String kind) {
        return elements.stream()
                .filter(element -> element.values().containsKey(kind))
                .count();
    }

    private static String symbol(Material element) {
        return element.element().orElseThrow().symbol();
    }
}
