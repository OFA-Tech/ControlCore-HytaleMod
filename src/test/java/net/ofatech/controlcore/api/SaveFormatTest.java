package net.ofatech.controlcore.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import net.ofatech.controlcore.domain.guard.DomainException;
import org.junit.jupiter.api.Test;

class SaveFormatTest {

    @Test
    void versionsStartAtOne() {
        assertThatThrownBy(() -> SaveFormat.version(0)).isInstanceOf(DomainException.class);
        assertThat(SaveFormat.version(1).current()).isEqualTo(1);
    }

    @Test
    void aStepMustStartBelowTheCurrentVersion() {
        assertThatThrownBy(() -> SaveFormat.version(2).upgrade(2, old -> old)).isInstanceOf(DomainException.class);
        assertThatThrownBy(() -> SaveFormat.version(2).upgrade(-1, old -> old)).isInstanceOf(DomainException.class);
    }

    @Test
    void theSameStepTwiceIsRefused() {
        SaveFormat format = SaveFormat.version(2).upgrade(1, old -> old);

        assertThatThrownBy(() -> format.upgrade(1, old -> old)).isInstanceOf(DomainException.class);
    }

    @Test
    void aGapBetweenVersionsIsNamed() {
        SaveFormat format = SaveFormat.version(3).upgrade(1, old -> old);

        assertThatThrownBy(format::check).isInstanceOf(DomainException.class).hasMessageContaining("version 2");
    }

    @Test
    void theStepFromVersionZeroIsOptional() {
        SaveFormat format = SaveFormat.version(2).upgrade(1, old -> old);

        assertThatCode(format::check).doesNotThrowAnyException();
        assertThat(format.step(0)).isEmpty();
    }

    @Test
    void addingAStepLeavesTheOriginalFormatAlone() {
        SaveFormat base = SaveFormat.version(2);
        base.upgrade(1, old -> old);

        assertThat(base.step(1)).isEmpty();
    }
}
