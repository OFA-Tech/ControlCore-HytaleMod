package net.ofatech.controlcore.application.blocks;

import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.block.BlockChange;

/** The block change this thread is busy with. */
public final class CurrentChange {

    private final ThreadLocal<BlockChange> change = new ThreadLocal<>();

    public CurrentChange() {}

    public Optional<BlockChange> get() {
        return Optional.ofNullable(change.get());
    }

    <T> T during(BlockChange now, Supplier<T> work) {
        change.set(now);
        try {
            return work.get();
        } finally {
            change.remove();
        }
    }
}
