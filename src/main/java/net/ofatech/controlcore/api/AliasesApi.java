package net.ofatech.controlcore.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Server-wide short names for commands, made by admins. An alias runs its command as whoever typed it, with their own
 * rights, and passes on what they typed after the name. Every change is in History.
 *
 * @since API 2.27.0
 */
public interface AliasesApi {

    /**
     * One alias.
     *
     * @param name what is typed, without the slash
     * @param command what it runs, without the slash
     * @param by who made it, or empty for the console or a mod
     * @param at when
     * @param working whether the game has it now; false while its command is missing
     */
    record Alias(String name, String command, Optional<PlayerId> by, Instant at, boolean working) {}

    /**
     * The same API with one player's rights: only admins see or change anything.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    AliasesApi actingFor(PlayerId player);

    /**
     * All aliases.
     *
     * @return the aliases, oldest first
     */
    List<Alias> list();

    /**
     * Makes an alias.
     *
     * @param name up to 32 letters, digits and dashes, not yet a command or an alias
     * @param command an existing command that is not an alias, with any arguments it should always have
     * @return success, or an error such as {@code Aliases.NameTaken} or {@code Aliases.NoTarget}
     */
    Result<Void> add(String name, String command);

    /**
     * Removes an alias.
     *
     * @param name the alias; case does not matter
     * @return success, or an error such as {@code Aliases.Unknown}
     */
    Result<Void> remove(String name);
}
