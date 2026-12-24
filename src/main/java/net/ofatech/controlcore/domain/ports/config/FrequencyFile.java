package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import net.ofatech.controlcore.domain.model.frequency.Frequency;

/** Where frequencies are kept, and how they are written as JSON. */
public interface FrequencyFile {

    Path path();

    String write(List<Frequency> frequencies);

    /** Throws a {@link RuntimeException} if any part cannot be used, so none is left out without a word. */
    List<Frequency> read(String json);

    String writeOne(Frequency frequency);

    /** Throws a {@link RuntimeException} if the text is not a frequency. */
    Frequency readOne(String json);
}
