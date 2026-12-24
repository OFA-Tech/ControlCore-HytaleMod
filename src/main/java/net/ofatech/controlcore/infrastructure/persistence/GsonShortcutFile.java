package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.ports.config.ShortcutFile;

public record GsonShortcutFile(Path path) implements ShortcutFile {

    private static final Gson GSON = new Gson();

    private record Saved(String name, String command, boolean confirm) {}

    @Override
    public String write(List<Shortcut> shortcuts) {
        return GSON.toJson(shortcuts.stream()
                .map(shortcut -> new Saved(shortcut.name(), shortcut.command(), shortcut.confirm()))
                .toList());
    }

    @Override
    public List<Shortcut> read(String json) {
        return Arrays.stream(GSON.fromJson(json, Saved[].class))
                .map(saved -> new Shortcut(saved.name(), saved.command(), saved.confirm()))
                .toList();
    }
}
