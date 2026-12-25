package net.ofatech.controlcore.infrastructure.platforms.hytale.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class HytaleSettingsKeysTest {

    @Test
    void theKeysTheCheckKnowsAreTheCodecsOwn() {
        assertThat(HytaleSettingsProvider.keys())
                .containsKey("ControlPanelEnabled")
                .hasSize(ControlCoreConfig.CODEC.getEntries().size())
                .allSatisfy((key, type) -> assertThat(type.describe()).startsWith("boolean"));
    }
}
