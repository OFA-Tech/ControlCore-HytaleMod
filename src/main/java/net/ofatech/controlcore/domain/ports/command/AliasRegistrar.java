package net.ofatech.controlcore.domain.ports.command;

import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Adds and takes away the commands that only forward to another command, while the server runs. */
public interface AliasRegistrar {

    /**
     * The new command runs {@code command}, then whatever was typed after the name, as whoever typed it and with
     * their own rights. {@code mayRun} is asked first for a player. Returns what takes the command away again.
     */
    Runnable register(String name, String command, BiPredicate<PlayerId, String> mayRun);
}
