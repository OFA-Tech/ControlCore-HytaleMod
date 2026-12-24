package net.ofatech.controlcore.domain.model.hub;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.hub.HubElement.Accent;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.Mark;
import net.ofatech.controlcore.domain.model.hub.HubElement.Progress;
import net.ofatech.controlcore.domain.model.hub.HubElement.Slider;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.Test;

class HubElementTest {

    private static final Text TEXT = Text.of("Lord");

    @Test
    void aCardIsPlainUntilTheModSaysOtherwise() {
        Card card = Card.of("lord", TEXT, TEXT);

        assertThat(card.accent()).isEqualTo(Accent.NONE);
        assertThat(card.mark()).isEqualTo(Mark.PLAIN);
        assertThat(card.button()).isEmpty();

        Card changed = card.withAccent(Accent.RED).withMark(Mark.DONE).withButton(HubButton.of("open", TEXT));
        assertThat(changed.accent()).isEqualTo(Accent.RED);
        assertThat(changed.mark()).isEqualTo(Mark.DONE);
        assertThat(changed.button()).contains(HubButton.of("open", TEXT));
        assertThat(changed.id()).isEqualTo("lord");
    }

    @Test
    void aMarkIsAlwaysSaidInWordsToo() {
        Card card = Card.of("lord", TEXT, TEXT);

        assertThat(card.state().fallbackText()).isEmpty();
        for (Mark mark : Mark.values()) {
            assertThat(card.withMark(mark).state().fallbackText().isBlank())
                    .as(mark.name())
                    .isEqualTo(mark == Mark.PLAIN);
        }
        assertThat(card.withMark(Mark.LOCKED, Text.of("Needs level 5")).state()).isEqualTo(Text.of("Needs level 5"));
        assertThatThrownBy(() -> card.withMark(Mark.DONE, Text.of(" ")))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("lord");
    }

    @Test
    void aPageIdNeedsTheModInFront() {
        assertThat(HubPage.of("vampires:clan", TEXT, player -> List.of()).id()).isEqualTo("vampires:clan");
        assertThatThrownBy(() -> HubPage.of("clan", TEXT, player -> List.of()))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("clan");
    }

    @Test
    void progressStaysBetweenEmptyAndFull() {
        assertThat(Progress.of("blood", TEXT, 5, 0).fraction()).isZero();
        assertThat(Progress.of("blood", TEXT, 5, 10).fraction()).isEqualTo(0.5);
        assertThat(Progress.of("blood", TEXT, 15, 10).fraction()).isEqualTo(1);
        assertThat(Progress.of("blood", TEXT, -5, 10).fraction()).isZero();
    }

    @Test
    void aSliderWithItsEndsSwappedIsRefused() {
        assertThatThrownBy(() -> Slider.of("size", TEXT, 5, 10, 1, 1))
                .isInstanceOf(DomainException.class)
                .hasMessageContaining("size");
    }
}
