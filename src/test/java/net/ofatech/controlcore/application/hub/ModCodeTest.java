package net.ofatech.controlcore.application.hub;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class ModCodeTest {

    @Test
    void aFailingClickDoesNotPutWhatWasTypedInTheLog() {
        RecordingLog log = new RecordingLog();

        new ModCode("The page", "mod:x", new ModNames(), log).ask("onClick", () -> {
            throw new IllegalStateException("cannot take hunter2");
        });

        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("hunter2"));
    }
}
