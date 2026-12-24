package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.ports.config.FrequencyFile;

public record GsonFrequencyFile(Path path) implements FrequencyFile {

    private static final Gson GSON = new Gson();

    // Boxed, so a value that is missing is a mistake and not false.
    private record Saved(String id, String owner, String name, Boolean isPublic, String created) {}

    private record SavedList(List<Saved> frequencies) {}

    @Override
    public String write(List<Frequency> frequencies) {
        return GSON.toJson(
                new SavedList(frequencies.stream().map(GsonFrequencyFile::saved).toList()));
    }

    @Override
    public List<Frequency> read(String json) {
        SavedList saved = Guard.notNull(GSON.fromJson(json, SavedList.class), "frequencies");
        List<Frequency> read = Guard.notNull(saved.frequencies(), "frequencies").stream()
                .map(GsonFrequencyFile::frequency)
                .toList();
        Set<String> ids = new HashSet<>();
        for (Frequency frequency : read) {
            if (!ids.add(frequency.id())) {
                throw new DomainException("two frequencies have the id " + frequency.id());
            }
        }
        return read;
    }

    @Override
    public String writeOne(Frequency frequency) {
        return GSON.toJson(saved(frequency));
    }

    @Override
    public Frequency readOne(String json) {
        return frequency(GSON.fromJson(json, Saved.class));
    }

    private static Saved saved(Frequency frequency) {
        return new Saved(
                frequency.id(),
                frequency.owner().toString(),
                frequency.name(),
                frequency.isPublic(),
                frequency.created().toString());
    }

    private static Frequency frequency(Saved saved) {
        Guard.notNull(saved, "frequency");
        return new Frequency(
                saved.id(),
                PlayerId.of(UUID.fromString(Guard.notNull(saved.owner(), "owner"))),
                saved.name(),
                Guard.notNull(saved.isPublic(), "isPublic"),
                Instant.parse(Guard.notNull(saved.created(), "created")));
    }
}
