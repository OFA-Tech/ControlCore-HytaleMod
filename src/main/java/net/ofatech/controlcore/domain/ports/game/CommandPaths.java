package net.ofatech.controlcore.domain.ports.game;

import java.util.Optional;
import java.util.regex.Pattern;

/** Which command the game would run for a text. */
public interface CommandPaths {

    Pattern PATH = Pattern.compile("[a-z0-9_?:-]+(?: +[a-z0-9_?:-]+)*", Pattern.CASE_INSENSITIVE);

    /** Resolves a path written in a rule or privacy declaration, without accepting trailing arguments. */
    default Optional<String> namedPath(String text) {
        if (text == null || !PATH.matcher(text.strip()).matches()) {
            return Optional.empty();
        }
        String input = text.strip().replaceAll(" +", " ");
        int words = input.split(" ").length;
        return resolve(input).filter(path -> path.split(" ").length == words);
    }

    static boolean covers(String parent, String path) {
        return path.equals(parent) || path.startsWith(parent + " ");
    }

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
