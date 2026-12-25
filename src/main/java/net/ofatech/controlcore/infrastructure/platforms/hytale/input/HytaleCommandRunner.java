package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.console.ConsoleSender;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleCommandRunner implements CommandRunner, AutoCloseable {

    private final Log log;
    private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

    public HytaleCommandRunner(Log log) {
        this.log = log;
    }

    @Override
    public void runAs(PlayerId player, String command) {
        runInBackground("command /" + name(command), () -> {
            PlayerRef sender = Universe.get().getPlayer(player.value());
            if (sender == null) {
                return;
            }
            CommandManager.get().handleCommand(sender, command).join();
        });
    }

    @Override
    public void runAsServer(String command) {
        runInBackground(
                "server command /" + name(command),
                () -> CommandManager.get()
                        .handleCommand(ConsoleSender.INSTANCE, command)
                        .join());
    }

    @Override
    public void runInBackground(String description, Runnable work) {
        try {
            threads.execute(() -> {
                try {
                    work.run();
                } catch (RuntimeException e) {
                    log.error("Failed to run " + description, withoutText(e));
                }
            });
        } catch (RejectedExecutionException e) {
            log.warn("Not running " + description + ": the server is shutting down");
        }
    }

    /** The arguments may hold a secret; only the command's name is logged. */
    private static String name(String command) {
        return command.strip().split("\\s+", 2)[0];
    }

    /** A failure's message may quote what was typed or saved: keeps its kind and where it happened. */
    public static Throwable withoutText(Throwable failure) {
        Throwable root = failure;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        RuntimeException safe = new RuntimeException(root.getClass().getName());
        safe.setStackTrace(root.getStackTrace());
        return safe;
    }

    @Override
    public void close() {
        threads.shutdown();
    }
}
