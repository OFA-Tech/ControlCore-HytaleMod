package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.aliases.Alias;
import net.ofatech.controlcore.domain.ports.config.AliasFile;

public final class GsonAliasFile implements AliasFile {

    private static final Gson GSON = new Gson();

    private record Saved(String name, String command, String by, String at) {}

    private final Path path;

    public GsonAliasFile(Path path) {
        this.path = path;
    }

    @Override
    public Path path() {
        return path;
    }

    @Override
    public String write(List<Alias> aliases) {
        return GSON.toJson(aliases.stream()
                .map(alias -> new Saved(
                        alias.name(),
                        alias.command(),
                        alias.by().map(id -> id.value().toString()).orElse(null),
                        alias.at().toString()))
                .toList());
    }

    @Override
    public List<Alias> read(String json) {
        return Arrays.stream(GSON.fromJson(json, Saved[].class))
                .map(saved -> new Alias(
                        Objects.requireNonNull(saved.name()),
                        Objects.requireNonNull(saved.command()),
                        Optional.ofNullable(saved.by()).map(UUID::fromString).map(PlayerId::of),
                        Instant.parse(saved.at())))
                .toList();
    }
}
