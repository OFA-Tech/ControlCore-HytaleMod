package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.command.system.CommandRegistry;
import java.util.concurrent.CompletableFuture;
import java.util.function.BiPredicate;
import javax.annotation.Nonnull;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.command.AliasRegistrar;

public final class HytaleAliasRegistrar implements AliasRegistrar {

    private final CommandRegistry registry;

    public HytaleAliasRegistrar(CommandRegistry registry) {
        this.registry = registry;
    }

    @Override
    public Runnable register(String name, String command, BiPredicate<PlayerId, String> mayRun) {
        var registration = registry.registerCommand(new Forwarder(name, command, mayRun));
        if (registration == null) {
            throw new IllegalStateException("The game refused the command alias /" + name);
        }
        return registration::unregister;
    }

    private static final class Forwarder extends AbstractCommand {

        private final String command;
        private final BiPredicate<PlayerId, String> mayRun;

        @SuppressWarnings("this-escape")
        Forwarder(String name, String command, BiPredicate<PlayerId, String> mayRun) {
            super(name, "Runs /" + command);
            this.command = command;
            this.mayRun = mayRun;
            setAllowsExtraArguments(true);
            requireNoPermission();
        }

        @Override
        protected CompletableFuture<Void> execute(@Nonnull CommandContext context) {
            String typed = context.getInputString().strip();
            int space = typed.indexOf(' ');
            String line = space < 0 ? command : command + typed.substring(space);
            // Forwarding does not pass the chat filter, so a player whose commands are stopped is asked about here.
            if (context.isPlayer() && !mayRun.test(PlayerId.of(context.sender().getUuid()), line)) {
                return CompletableFuture.completedFuture(null);
            }
            // The sender itself, so the target checks that player's own rights.
            return CommandManager.get().handleCommand(context.sender(), line);
        }
    }
}
