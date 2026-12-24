package net.ofatech.controlcore.domain.ports.config;

import java.util.List;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;

/** Turns waiting items into JSON and back. */
public interface WaitingText {

    /**
     * What a save has in it.
     *
     * @param damaged the JSON of each item that cannot be read
     */
    record Found(List<WaitingItem> items, List<String> damaged) {}

    /** @param damaged JSON from {@link #read} to keep behind the items */
    String write(List<WaitingItem> items, List<String> damaged);

    Found read(String json);
}
