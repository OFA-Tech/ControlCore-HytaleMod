package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;

public final class JsonSettingsFiles implements SettingsFiles {

    // Gson only tells the line in the reader's text form; a test pins it.
    private static final Pattern LINE = Pattern.compile("line (\\d+)");

    private final Path directory;
    private final Map<String, SettingType<?>> settingsKeys;

    public JsonSettingsFiles(Path directory, Map<String, SettingType<?>> settingsKeys) {
        this.directory = directory;
        this.settingsKeys = Map.copyOf(settingsKeys);
    }

    @Override
    public Map<String, SettingType<?>> settingsKeys() {
        return settingsKeys;
    }

    @Override
    public List<Entry> entries(File file) {
        List<Entry> entries = new ArrayList<>();
        try (Reader text = Files.newBufferedReader(directory.resolve(file.fileName()));
                JsonReader reader = new JsonReader(text)) {
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                Matcher line = LINE.matcher(reader.toString());
                int at = line.find() ? Integer.parseInt(line.group(1)) : 0;
                entries.add(entry(key, at, JsonParser.parseReader(reader)));
            }
            reader.endObject();
        } catch (IOException | RuntimeException unreadable) {
            return List.of();
        }
        return entries;
    }

    private static Entry entry(String key, int line, JsonElement value) {
        boolean single = value.isJsonPrimitive();
        return new Entry(
                key,
                line,
                single ? Optional.of(value.getAsString()) : Optional.empty(),
                single && value.getAsJsonPrimitive().isString(),
                value.isJsonNull());
    }
}
