package net.ofatech.controlcore.infrastructure.platforms.hytale.materials;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class HytaleGameItemsTest {

    private final RecordingLog log = new RecordingLog();
    private final List<String> marked = new ArrayList<>();

    @Test
    void anItemThatFailsDoesNotKeepTheOthersFromTheirTag() {
        HytaleGameItems.markEach(List.of("Iron", "Bad_A", "Gold", "Bad_B", "Tin"), id -> id, this::mark, log);

        assertThat(marked).containsExactly("Iron", "Gold", "Tin");
        assertThat(log.lines)
                .singleElement()
                .satisfies(line ->
                        assertThat(line).startsWith("ERROR").contains("2 ").contains("Bad_A"));
    }

    @Test
    void anItemWithoutAReadableIdIsCountedToo() {
        HytaleGameItems.markEach(
                List.of("Bad_A", "Tin"),
                id -> {
                    if (id.startsWith("Bad")) {
                        throw new IllegalStateException("no id");
                    }
                    return id;
                },
                this::mark,
                log);

        assertThat(marked).containsExactly("Tin");
        assertThat(log.lines).hasSize(1);
    }

    @Test
    void nothingIsLoggedWhenAllWork() {
        HytaleGameItems.markEach(List.of("Iron", "Tin"), id -> id, this::mark, log);

        assertThat(marked).containsExactly("Iron", "Tin");
        assertThat(log.lines).isEmpty();
    }

    private void mark(String id) {
        if (id.equals("Bad_A")) {
            throw new IllegalStateException(id);
        }
        if (id.equals("Bad_B")) {
            throw new NoSuchMethodError(id);
        }
        marked.add(id);
    }
}
