package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.domain.model.aliases.Alias;

/** Where the command aliases are kept, and how they are written as JSON. */
public interface AliasFile {

    Path path();

    String write(List<Alias> aliases);

    /** Throws a {@link RuntimeException} if the text is not a list of aliases. */
    List<Alias> read(String json);
}
