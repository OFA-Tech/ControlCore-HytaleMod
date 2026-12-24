package net.ofatech.controlcore.domain.ports.game;

import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.material.MaterialForm;

/** The game's own items and liquids that are made of a material on the list. */
public interface GameItems {

    /** The material and form of the game's items, by item id. */
    Map<String, MaterialForm> items();

    /** The material ids of the game's liquids, by liquid id. */
    Map<String, String> liquids();

    /**
     * Marks the items of every mod, so recipes at the game's own workbenches can ask for a material. The function is
     * asked once the server has started and again for items that are loaded later.
     */
    void markWith(Function<String, Optional<MaterialForm>> formOf);
}
