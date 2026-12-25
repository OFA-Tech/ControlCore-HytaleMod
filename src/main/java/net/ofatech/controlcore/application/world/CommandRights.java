package net.ofatech.controlcore.application.world;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * What Hytale answers for one of its registered commands, asked at each call. A mod without a player ({@code who} empty)
 * is trusted. A command or permission that cannot be found, or a module that fails, is {@code UNKNOWN}, which callers
 * treat as no.
 */
final class CommandRights {

    enum Answer {
        YES,
        NO,
        UNKNOWN
    }

    private final CommandPermissions permissions;
    private final Log log;

    CommandRights(CommandPermissions permissions, Log log) {
        this.permissions = permissions;
        this.log = log;
    }

    Answer ask(Optional<PlayerId> who, List<String> command) {
        return answer(who, String.join(" ", command), player -> permissions.may(player, command));
    }

    /** A usage variant of a command, such as {@code spawn <player>}. */
    Answer askVariant(Optional<PlayerId> who, List<String> command, int requiredArguments) {
        return answer(
                who,
                String.join(" ", command) + " with " + requiredArguments + " arguments",
                player -> permissions.mayVariant(player, command, requiredArguments));
    }

    private Answer answer(
            Optional<PlayerId> who, String shown, java.util.function.Function<PlayerId, Optional<Boolean>> lookup) {
        if (who.isEmpty()) {
            return Answer.YES;
        }
        try {
            Supplier<Answer> missing = () -> {
                log.warn("Hytale has no permission for the command '" + shown + "'.");
                return Answer.UNKNOWN;
            };
            return lookup.apply(who.get())
                    .map(may -> may ? Answer.YES : Answer.NO)
                    .orElseGet(missing);
        } catch (RuntimeException e) {
            Failures.throwIfFatal(e);
            log.warn("Could not ask Hytale whether " + who.get() + " may use '" + shown + "': "
                    + Failures.withoutText(e));
            return Answer.UNKNOWN;
        }
    }
}
