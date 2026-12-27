package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.command.system.CommandSender;
import com.hypixel.hytale.server.core.command.system.ParseResult;
import com.hypixel.hytale.server.core.command.system.ParserContext;
import com.hypixel.hytale.server.core.command.system.Tokenizer;
import com.hypixel.hytale.server.core.command.system.arguments.system.FlagArg;
import com.hypixel.hytale.server.core.command.system.basecommands.AbstractCommandCollection;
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
        return resolve(command, null);
    }

    static Optional<String> authorized(CommandSender sender, String command) {
        return resolve(command, sender);
    }

    private static Optional<String> resolve(String command, CommandSender sender) {
        int end = command.indexOf(' ');
        String first = (end < 0 ? command : command.substring(0, end)).toLowerCase(Locale.ROOT);
        AbstractCommand current = CommandManager.get().resolveCommand(first);
        if (current == null) {
            return Optional.empty();
        }
        ParseResult parsed = new ParseResult();
        List<String> tokens = Tokenizer.parseArguments(command, parsed);
        if (parsed.failed() || tokens == null || tokens.isEmpty()) {
            return Optional.empty();
        }
        ParserContext context = ParserContext.of(tokens, command, parsed);
        if (parsed.failed()) {
            return Optional.empty();
        }
        context.convertToSubCommand(); // Command name is the first parser token, not a subcommand or argument.
        StringBuilder path = new StringBuilder(current.getName());
        while (context.getNumPreOptSingleValueTokensBeforeListTokens() >= 0) {
            String word = context.getPreOptionalSingleValueToken(0);
            AbstractCommand sub = word == null ? null : current.getSubCommand(word);
            if (sub != null) {
                current = sub;
                path.append(' ').append(current.getName());
                context.convertToSubCommand();
                continue;
            }
            int count = context.getNumPreOptionalTokens();
            AbstractCommand variant = current.getVariantByArgCount(count);
            if (variant == null) {
                break;
            }
            // Registered variants cannot have the same arity as their base command.
            current = variant;
        }
        if (sender != null
                && (context.isHelpSpecified()
                        || (current instanceof AbstractCommandCollection && context.getNumPreOptionalTokens() != 0)
                        || missingConfirmation(current, context)
                        || context.getNumPreOptionalTokens() < requiredParameters(current)
                        || !current.hasPermission(sender)
                        || !mayUseOptions(current, context, sender))) {
            return Optional.empty();
        }
        return Optional.of(path.toString());
    }

    private static boolean missingConfirmation(AbstractCommand command, ParserContext context) {
        // Hytale registers an undocumented flag for mandatory confirmation, not a value option.
        var confirm = command.getOptionalArguments().get("confirm");
        return confirm instanceof FlagArg && "".equals(confirm.getDescription()) && !context.isConfirmationSpecified();
    }

    private static int requiredParameters(AbstractCommand command) {
        return command.getRequiredArguments().stream()
                .mapToInt(arg -> arg.getArgumentType().getNumberOfParameters())
                .sum();
    }

    private static boolean mayUseOptions(AbstractCommand command, ParserContext context, CommandSender sender) {
        for (var entry : context.getOptionalArgs()) {
            var option = command.getOptionalArgument(entry.getKey());
            if (option == null || !option.hasPermission(sender)) {
                return false;
            }
        }
        return true;
    }
}
