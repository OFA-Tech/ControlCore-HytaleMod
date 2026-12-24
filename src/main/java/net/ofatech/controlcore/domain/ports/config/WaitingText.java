package net.ofatech.controlcore.domain.ports.config;

import java.util.List;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;

/** Turns waiting items into JSON and back. */
public interface WaitingText {

    String write(List<WaitingItem> items);

    List<WaitingItem> read(String json);
}
