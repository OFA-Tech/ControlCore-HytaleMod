package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;

/** Which command the game would run for a text. */
public interface CommandPaths {

    /**
     * The command and the subcommands the game would reach, each by its own name, in lower case and with aliases
     * resolved: {@code "g r now"} may give {@code "ghost return"}. Words that are not subcommands, options and
     * arguments end the path.
     *
     * @param command the text as the game gets it, without the leading slash
     * @return empty when no command has that name
     */
    Optional<String> resolve(String command);
}
