package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;

public final class JsonSettingsFiles implements SettingsFiles {

    // Gson only tells the line in the reader's text form; a test pins it.
    private static final long MOST_BYTES = 1024 * 1024;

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
    public Content entries(File file) {
        Path path = directory.resolve(file.fileName());
        List<Entry> entries = new ArrayList<>();
        try {
            if (Files.size(path) > MOST_BYTES) {
                return new Content(State.TOO_LARGE, List.of());
            }
            try (Reader text = Files.newBufferedReader(path);
                    JsonReader reader = new JsonReader(text)) {
                // As whoever loads the file reads it: Hytale takes no comments in Settings.json, the stores do.
                reader.setStrictness(file == File.SETTINGS ? Strictness.LEGACY_STRICT : Strictness.LENIENT);
                reader.beginObject();
                while (reader.hasNext()) {
                    String key = reader.nextName();
                    Matcher line = LINE.matcher(reader.toString());
                    int at = line.find() ? Integer.parseInt(line.group(1)) : 0;
                    entries.add(entry(key, at, JsonParser.parseReader(reader)));
                }
                reader.endObject();
                if (reader.peek() != JsonToken.END_DOCUMENT) {
                    return new Content(State.BROKEN, List.of());
                }
            }
        } catch (NoSuchFileException absent) {
            return new Content(State.READ, List.of());
        } catch (IOException | RuntimeException broken) {
            return new Content(State.BROKEN, List.of());
        }
        return new Content(State.READ, entries);
    }

    private static Map<String, Optional<String>> fields(JsonObject object) {
        Map<String, Optional<String>> fields = new LinkedHashMap<>();
        object.entrySet().forEach(field -> {
            JsonElement node = JsonSettingPermissionStore.unwrapped(field.getValue());
            if (!node.isJsonNull()) {
                fields.put(field.getKey(), node.isJsonPrimitive() ? Optional.of(node.getAsString()) : Optional.empty());
            }
        });
        return fields;
    }

    private static Entry entry(String key, int line, JsonElement value) {
        boolean single = value.isJsonPrimitive();
        return new Entry(
                key,
                line,
                single ? Optional.of(value.getAsString()) : Optional.empty(),
                single && value.getAsJsonPrimitive().isString(),
                value.isJsonNull(),
                value.isJsonObject() ? Optional.of(fields(value.getAsJsonObject())) : Optional.empty());
    }
}
