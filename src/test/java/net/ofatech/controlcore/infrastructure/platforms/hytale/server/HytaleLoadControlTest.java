package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.HytaleServerConfig;
import com.hypixel.hytale.server.core.Options;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class HytaleLoadControlTest {

    // Hytale's config classes read the server's start options when they load.
    @BeforeAll
    static void hytaleOptions() throws IOException {
        Options.parse(new String[] {"--bare"});
    }

    private static final class Forest implements HytaleLoadControl.Spawn {
        boolean on = true;
        boolean marked;

        @Override
        public boolean on() {
            return on;
        }

        @Override
        public void set(boolean on) {
            this.on = on;
        }

        @Override
        public void markChanged() {
            marked = true;
        }
    }

    private final HytaleServerConfig server = new HytaleServerConfig();
    private final Forest forest = new Forest();
    private final List<Integer> applied = new ArrayList<>();
    private final HytaleLoadControl control = new HytaleLoadControl(
            () -> server,
            applied::add,
            name -> Optional.ofNullable(Map.of("forest", forest).get(name)));

    @Test
    void theViewDistanceIsWhatTheServerConfigHolds() {
        server.setMaxViewRadius(12);

        assertThat(control.viewDistance()).isEqualTo(12);
    }

    @Test
    void aChangeToBeSavedIsLeftMarkedForHytaleToSaveAndIsAppliedToPlayersAtOnce() {
        server.consumeHasChanged();

        control.setViewDistance(6, true);

        assertThat(server.getMaxViewRadius()).isEqualTo(6);
        assertThat(applied).containsExactly(6);
        assertThat(server.consumeHasChanged()).isTrue();
    }

    @Test
    void aTemporaryChangeIsAppliedButLeavesNothingForHytaleToSave() {
        server.consumeHasChanged();

        control.setViewDistance(4, false);

        assertThat(server.getMaxViewRadius()).isEqualTo(4);
        assertThat(applied).containsExactly(4);
        assertThat(server.consumeHasChanged()).isFalse();
    }

    @Test
    void aTemporaryChangeKeepsAnEarlierUnsavedChangeOfTheConfigWaiting() {
        server.consumeHasChanged();
        server.setMotd("A new message");

        control.setViewDistance(4, false);

        assertThat(server.getMaxViewRadius()).isEqualTo(4);
        assertThat(server.consumeHasChanged()).isTrue();
    }

    @Test
    void restoringTheViewDistanceWithSaveMarksTheConfigForSavingAgain() {
        server.consumeHasChanged();
        control.setViewDistance(4, false);
        assertThat(server.consumeHasChanged()).isFalse();

        control.setViewDistance(10, true);

        assertThat(server.getMaxViewRadius()).isEqualTo(10);
        assertThat(applied).containsExactly(4, 10);
        assertThat(server.consumeHasChanged()).isTrue();
    }

    @Test
    void spawningIsReadFromTheWorldAndUnknownWorldsHaveNone() {
        forest.on = false;

        assertThat(control.spawning("forest")).contains(false);
        assertThat(control.spawning("desert")).isEmpty();
    }

    @Test
    void turningSpawningOffChangesTheWorldWithoutMarkingItForSaving() {
        control.setSpawning("forest", false);

        assertThat(forest.on).isFalse();
        assertThat(forest.marked).isFalse();
    }

    @Test
    void turningSpawningBackOnMarksTheWorldSoItIsSavedOn() {
        forest.on = false;

        control.setSpawning("forest", true);

        assertThat(forest.on).isTrue();
        assertThat(forest.marked).isTrue();
    }

    @Test
    void anUnknownWorldIsLeftAlone() {
        control.setSpawning("desert", false);

        assertThat(forest.on).isTrue();
        assertThat(forest.marked).isFalse();
    }
}
