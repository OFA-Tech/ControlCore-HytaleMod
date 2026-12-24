package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.api.BlockBreak;
import net.ofatech.controlcore.api.BlockChangesApi;
import net.ofatech.controlcore.api.BlockGuard;
import net.ofatech.controlcore.application.blocks.BlockChangeService;
import net.ofatech.controlcore.application.blocks.CurrentChange;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(BlockChangesApi.class)
public final class BlockChangesApiService implements BlockChangesApi {

    private final BlockChangeService blocks;
    private final CurrentChange current;

    public BlockChangesApiService(BlockChangeService blocks, CurrentChange current) {
        this.blocks = blocks;
        this.current = current;
    }

    @Override
    public Result<BlockBreak> prepareBreak(BlockActor actor, BlockSpot at) {
        return blocks.prepareBreak(actor, at);
    }

    @Override
    public Result<Void> place(BlockActor actor, BlockSpot at, String blockId, int rotation) {
        return blocks.place(actor, at, blockId, rotation);
    }

    @Override
    public Result<Void> ask(BlockActor actor, BlockSpot at, BlockChange.Kind kind) {
        return blocks.ask(actor, at, kind);
    }

    @Override
    public Subscription guard(String modId, BlockGuard guard) {
        return blocks.guard(modId, guard);
    }

    @Override
    public Optional<BlockChange> current() {
        return current.get();
    }
}
