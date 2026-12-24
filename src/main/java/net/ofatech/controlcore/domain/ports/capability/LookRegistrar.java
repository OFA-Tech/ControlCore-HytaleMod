package net.ofatech.controlcore.domain.ports.capability;

import java.util.Set;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.text.Text;

/** Hands looks to the game. */
public interface LookRegistrar {

    /** The names every kit must define. */
    Set<String> kitNames();

    /** Reads a look that comes with ControlCore. */
    Theme load(String id, Text name);

    void add(Theme theme);

    /** Says which look a player has; asked each time something opens. */
    void follow(Function<PlayerId, String> lookOf);
}
