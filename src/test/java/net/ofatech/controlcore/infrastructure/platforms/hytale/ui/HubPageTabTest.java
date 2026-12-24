package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Accent;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Dropdown;
import net.ofatech.controlcore.domain.model.hub.HubElement.Empty;
import net.ofatech.controlcore.domain.model.hub.HubElement.Fact;
import net.ofatech.controlcore.domain.model.hub.HubElement.Field;
import net.ofatech.controlcore.domain.model.hub.HubElement.Heading;
import net.ofatech.controlcore.domain.model.hub.HubElement.Items;
import net.ofatech.controlcore.domain.model.hub.HubElement.Paragraph;
import net.ofatech.controlcore.domain.model.hub.HubElement.Person;
import net.ofatech.controlcore.domain.model.hub.HubElement.Progress;
import net.ofatech.controlcore.domain.model.hub.HubElement.SettingRow;
import net.ofatech.controlcore.domain.model.hub.HubElement.Slider;
import net.ofatech.controlcore.domain.model.hub.HubElement.Toggle;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class HubPageTabTest {

    private static final Path LOOKS = Path.of("src/main/resources/looks");
    private static final Text TEXT = Text.of("Text");

    private static final List<HubElement> ONE_OF_EACH = List.of(
            Heading.of("heading", TEXT),
            Paragraph.of("paragraph", TEXT),
            Fact.of("fact", TEXT, TEXT),
            Progress.of("progress", TEXT, 1, 2),
            Card.of("card", TEXT, TEXT),
            CardGrid.of("grid", List.of()),
            Items.of("items", List.of(TEXT)),
            Buttons.of("buttons", HubButton.of("button", TEXT)),
            Toggle.of("toggle", TEXT, true),
            Slider.of("slider", TEXT, 1, 0, 2, 1),
            Dropdown.of("dropdown", TEXT, "a", Map.of("a", TEXT)),
            Field.of("field", TEXT, "", 10),
            SettingRow.of("setting", "homes:max-homes"),
            Person.of("person", new PlayerInfo(PlayerId.of(new UUID(0, 1)), "Vlad"), TEXT),
            Empty.of("empty", TEXT));

    @Test
    void everyKindOfElementHasALayout() {
        assertThat(ONE_OF_EACH)
                .extracting(element -> (Object) element.getClass())
                .containsExactlyInAnyOrder((Object[]) HubElement.class.getPermittedSubclasses());
        assertThat(ONE_OF_EACH)
                .allSatisfy(element -> assertThat(LOOKS.resolve("layouts").resolve(HubPageTab.layoutOf(element)))
                        .isRegularFile());
    }

    @Test
    void everyAccentHasItsOwnStyleInTheKitAndNoneIsTheNormalCard() throws IOException {
        List<String> styles =
                Arrays.stream(Accent.values()).map(HubPageTab::titleStyle).toList();
        String kit = Files.readString(LOOKS.resolve("Slate/Kit.ui"));

        assertThat(styles).doesNotHaveDuplicates();
        assertThat(HubPageTab.titleStyle(Accent.NONE)).isEqualTo("CardTitle");
        assertThat(styles).allSatisfy(style -> assertThat(kit).contains("@" + style + " = "));
    }

    @Test
    void aBarIsAsWideAsItIsFull() {
        assertThat(HubPageTab.barWidth(Progress.of("bar", TEXT, 0, 10), 200)).isZero();
        assertThat(HubPageTab.barWidth(Progress.of("bar", TEXT, 5, 10), 200)).isEqualTo(100);
        assertThat(HubPageTab.barWidth(Progress.of("bar", TEXT, 50, 10), 200)).isEqualTo(200);
        assertThat(HubPageTab.barWidth(Progress.of("bar", TEXT, 5, 0), 200)).isZero();
    }
}
