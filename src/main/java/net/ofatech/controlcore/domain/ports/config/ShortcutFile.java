package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.domain.model.hub.Shortcut;

/** Where the shortcuts are kept, and how they are written as JSON. */
public interface ShortcutFile {

    Path path();

    String write(List<Shortcut> shortcuts);

    /** Throws a {@link RuntimeException} if the text is not a list of shortcuts. */
    List<Shortcut> read(String json);
}
