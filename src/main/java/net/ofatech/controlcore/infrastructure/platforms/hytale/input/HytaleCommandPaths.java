package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.command.system.ParseResult;
import com.hypixel.hytale.server.core.command.system.ParserContext;
import com.hypixel.hytale.server.core.command.system.Tokenizer;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;

/**
 * Resolves the way {@code CommandManager.handleCommand} does: the first word in lower case, aliases included, then
 * the subcommands and their aliases while the next word names one. A {@code --option} ends the path.
 */
public final class HytaleCommandPaths implements CommandPaths {

    @Override
    public Optional<String> resolve(String command) {
        int end = command.indexOf(' ');
        String first = (end < 0 ? command : command.substring(0, end)).toLowerCase(Locale.ROOT);
        AbstractCommand current = CommandManager.get().resolveCommand(first);
        if (current == null) {
            return Optional.empty();
        }
        ParseResult parsed = new ParseResult();
        List<String> tokens = Tokenizer.parseArguments(command, parsed);
        if (parsed.failed() || tokens == null) {
            return Optional.empty();
        }
        StringBuilder path = new StringBuilder(current.getName());
        for (String word : tokens.subList(1, tokens.size())) {
            if (ParserContext.isOptionalArgumentToken(word)) {
                break;
            }
            AbstractCommand sub = current.getSubCommand(word);
            if (sub == null) {
                break;
            }
            current = sub;
            path.append(' ').append(current.getName());
        }
        return Optional.of(path.toString());
    }
}
