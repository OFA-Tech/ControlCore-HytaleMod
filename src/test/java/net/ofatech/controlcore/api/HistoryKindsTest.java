package net.ofatech.controlcore.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import org.junit.jupiter.api.Test;

class HistoryKindsTest {

    /** {@code history().list()} maps them by name, so one missing here makes the whole list throw. */
    @Test
    void modsKnowEveryKindAndSourceTheHistoryRecords() {
        assertThat(names(HistoryApi.Kind.values())).containsAll(names(ChangeRecord.Kind.values()));
        assertThat(names(HistoryApi.Source.values())).containsAll(names(ChangeRecord.Source.values()));
    }

    private static java.util.List<String> names(Enum<?>[] values) {
        return Arrays.stream(values).map(Enum::name).toList();
    }
}
