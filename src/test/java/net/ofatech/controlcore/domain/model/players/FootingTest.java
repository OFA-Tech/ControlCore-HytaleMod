package net.ofatech.controlcore.domain.model.players;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.players.Footing.Cell;
import org.junit.jupiter.api.Test;

/** Where a player may be put down: the server's own look at the blocks. */
class FootingTest {

    private static final Cell AIR = new Cell(false, false, false);
    private static final Cell STONE = new Cell(true, false, false);
    private static final Cell WATER = new Cell(false, true, false);
    private static final Cell THORNS = new Cell(true, false, true);

    /** Stone up to y 63, air above, unless a test says otherwise. A null cell is one that is not loaded. */
    private final Map<String, Cell> changed = new HashMap<>();

    @Test
    void flatGroundIsFirmAlsoAtNegativeCoordinates() {
        assertThat(safe(0.5, 64, 0.5)).isTrue();
        assertThat(safe(-0.5, 64, -7.5)).isTrue();
        put(-1, 63, -8, AIR);
        assertThat(safe(-0.5, 64, -7.5)).isFalse();
    }

    @Test
    void aHalfBlockCountsAsGround() {
        put(0, 64, 0, STONE);

        assertThat(safe(0.5, 64.5, 0.5)).isTrue();
    }

    @Test
    void waterInAnyCellTheBodyTouchesIsNotSafe() {
        for (int y = 64; y <= 66; y++) {
            changed.clear();
            if (y == 64) {
                put(0, 64, 0, new Cell(true, true, false));
            } else {
                put(0, y, 0, WATER);
            }
            assertThat(safe(0.5, 64.5, 0.5)).as("water at %s", y).isFalse();
        }
    }

    @Test
    void theCellsBesideAreLookedAtWhenTheBodyReachesThem() {
        put(1, 65, 0, WATER);

        assertThat(safe(0.5, 64, 0.5)).isTrue();
        assertThat(safe(0.8, 64, 0.5)).isFalse();
    }

    @Test
    void aBlockThatHurtsUnderfootOrInTheBodyIsNotSafe() {
        put(0, 63, 0, THORNS);
        assertThat(safe(0.5, 64, 0.5)).isFalse();
        changed.clear();
        put(1, 63, 0, THORNS);
        assertThat(safe(0.8, 64, 0.5)).isFalse();
        changed.clear();
        put(0, 65, 0, THORNS);
        assertThat(safe(0.5, 64, 0.5)).isFalse();
    }

    @Test
    void whatIsNotLoadedIsNotSafe() {
        put(0, 65, 0, null);

        assertThat(safe(0.5, 64, 0.5)).isFalse();
    }

    @Test
    void theBottomAndTheTopOfTheWorldAreNotSafe() {
        assertThat(Footing.safe((x, y, z) -> Optional.of(y < 0 ? STONE : AIR), 0.5, 0, 0.5))
                .isFalse();
        assertThat(Footing.safe((x, y, z) -> Optional.of(y < 319 ? STONE : AIR), 0.5, 319, 0.5))
                .isFalse();
    }

    private void put(int x, int y, int z, Cell cell) {
        changed.put(x + " " + y + " " + z, cell);
    }

    private boolean safe(double x, double y, double z) {
        return Footing.safe(
                (cx, cy, cz) -> {
                    String at = cx + " " + cy + " " + cz;
                    return Optional.ofNullable(changed.containsKey(at) ? changed.get(at) : cy < 64 ? STONE : AIR);
                },
                x,
                y,
                z);
    }
}
