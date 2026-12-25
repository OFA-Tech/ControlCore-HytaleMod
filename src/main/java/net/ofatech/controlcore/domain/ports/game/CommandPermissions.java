package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** What Hytale itself asks before it runs one of its commands, so node names are never copied here. */
public interface CommandPermissions {

    /**
     * @param command the words of a registered command, such as {@code warp}, {@code set}
     * @return whether Hytale would let the player run it; empty if the command or its permission cannot be found
     */
    Optional<Boolean> may(PlayerId player, List<String> command);

    /**
     * The same for a usage variant of a registered command, which Hytale picks by how many arguments are given and
     * which has no name, such as {@code spawn <player>}.
     *
     * @param requiredArguments how many required arguments the variant takes
     */
    Optional<Boolean> mayVariant(PlayerId player, List<String> command, int requiredArguments);
}
