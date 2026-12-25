package net.ofatech.controlcore.domain.model.block;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Who wants to change a block. Use the factory methods, so a later field does not break your code.
 *
 * @param kind what acts
 * @param modId your mod's id
 * @param player the player who acts, or who owns the machine; empty for nature
 * @param machine where the machine stands; empty for anything else
 * @since API 2.10.0
 */
public record BlockActor(Kind kind, String modId, Optional<PlayerId> player, Optional<BlockSpot> machine) {

    /** What acts. */
    public enum Kind {
        /** A power or tool a player uses now. */
        PLAYER,
        /** A machine that works by itself. */
        MACHINE,
        /** Weather, meteors and the like. */
        NATURE
    }

    /**
     * Creates an actor.
     *
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank or a value is null
     */
    public BlockActor {
        Guard.notNull(kind, "kind");
        Guard.notBlank(modId, "modId");
        Guard.notNull(player, "player");
        Guard.notNull(machine, "machine");
    }

    /**
     * A power or tool a player uses now.
     *
     * @param modId your mod's id
     * @param player the player
     * @return the actor
     */
    public static BlockActor player(String modId, PlayerId player) {
        return new BlockActor(Kind.PLAYER, modId, Optional.of(Guard.notNull(player, "player")), Optional.empty());
    }

    /**
     * A machine that works by itself. In claims it is judged by its owner's own claims, trust and groups; the owner's
     * admin mode does not count.
     *
     * @param modId your mod's id
     * @param owner the player who owns it. Without an owner every change is refused.
     * @param block where the machine stands
     * @return the actor
     */
    public static BlockActor machine(String modId, Optional<PlayerId> owner, BlockSpot block) {
        return new BlockActor(Kind.MACHINE, modId, owner, Optional.of(Guard.notNull(block, "block")));
    }

    /**
     * Weather, meteors and the like. It belongs to nobody.
     *
     * @param modId your mod's id
     * @return the actor
     */
    public static BlockActor nature(String modId) {
        return new BlockActor(Kind.NATURE, modId, Optional.empty(), Optional.empty());
    }
}
