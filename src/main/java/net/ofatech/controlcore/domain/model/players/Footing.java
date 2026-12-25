package net.ofatech.controlcore.domain.model.players;

import java.util.Optional;

/** Whether a player put down at a point would stand on firm ground, dry and unhurt. */
public final class Footing {

    private static final double HALF_WIDTH = 0.325;
    private static final double HEIGHT = 1.85;
    private static final int WORLD_HEIGHT = 320;

    public record Cell(boolean solid, boolean fluid, boolean hurts) {}

    @FunctionalInterface
    public interface Cells {
        /** Empty when the cell cannot be told, such as one that is not loaded. */
        Optional<Cell> at(int x, int y, int z);
    }

    private Footing() {}

    public static boolean safe(Cells cells, double x, double y, double z) {
        int ground = floor(y - 0.1);
        int feet = floor(y + 0.01);
        int head = floor(y + HEIGHT);
        if (ground < 0 || head >= WORLD_HEIGHT) {
            return false;
        }
        if (!cells.at(floor(x), ground, floor(z)).map(Cell::solid).orElse(false)) {
            return false;
        }
        for (int cx = floor(x - HALF_WIDTH); cx <= floor(x + HALF_WIDTH); cx++) {
            for (int cz = floor(z - HALF_WIDTH); cz <= floor(z + HALF_WIDTH); cz++) {
                for (int cy = ground; cy <= head; cy++) {
                    // Fluid under a floor the body does not reach into does no harm; a block that hurts does.
                    boolean body = cy >= feet;
                    Optional<Cell> cell = cells.at(cx, cy, cz);
                    if (cell.isEmpty()
                            || cell.get().hurts()
                            || body && cell.get().fluid()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private static int floor(double value) {
        return (int) Math.floor(value);
    }
}
