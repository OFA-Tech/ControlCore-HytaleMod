package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.config.SettingsFiles;

public final class JsonSettingsFiles implements SettingsFiles {

    private static final int MOST_BYTES = 1024 * 1024;
    private static final Content BROKEN = new Content(State.BROKEN, List.of());

    // Gson only tells the line in the reader's text form; a test pins it.
    private static final Pattern LINE = Pattern.compile("line (\\d+)");

    private final Path directory;
    private final Map<String, SettingType<?>> settingsKeys;
    private final Predicate<String> hytaleReads;

    public JsonSettingsFiles(Path directory, Map<String, SettingType<?>> settingsKeys, Predicate<String> hytaleReads) {
        this.directory = directory;
        this.settingsKeys = Map.copyOf(settingsKeys);
        this.hytaleReads = hytaleReads;
    }

    @Override
    public Map<String, SettingType<?>> settingsKeys() {
        return settingsKeys;
    }

    @Override
    public Content entries(File file) {
        // Hytale replaces bytes that are not UTF-8; the stores refuse the file.
        boolean settings = file == File.SETTINGS;
        try {
            byte[] bytes;
            try (InputStream in = Files.newInputStream(directory.resolve(file.fileName()))) {
                bytes = in.readNBytes(MOST_BYTES + 1);
            }
            if (bytes.length > MOST_BYTES) {
                return new Content(State.TOO_LARGE, List.of());
            }
            String text = settings
                    ? new String(bytes, StandardCharsets.UTF_8)
                    : StandardCharsets.UTF_8
                            .newDecoder()
                            .decode(ByteBuffer.wrap(bytes))
                            .toString();
            return settings ? settingsEntries(text) : storeEntries(text, file == File.PERMISSIONS);
        } catch (NoSuchFileException absent) {
            return new Content(State.READ, List.of());
        } catch (IOException | RuntimeException broken) {
            return BROKEN;
        }
    }

    /** Hytale's own reader says whether the file loads, and it ignores what follows the object. */
    private Content settingsEntries(String text) throws IOException {
        if (!hytaleReads.test(text)) {
            return BROKEN;
        }
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.LENIENT);
            return new Content(State.READ, object(reader));
        }
    }

    /** The same call the stores make says what they accept; the walk adds the lines. */
    private static Content storeEntries(String text, boolean objectOnly) throws IOException {
        boolean refused = false;
        try {
            Map<String, JsonElement> read = JsonFile.GSON.fromJson(text, JsonFile.AS_READ_TYPE);
            // The permissions store also refuses what Gson reads as nothing or as an empty map.
            if (objectOnly && !(JsonFile.GSON.fromJson(text, JsonElement.class) instanceof JsonObject)) {
                return BROKEN;
            }
            if (read == null || read.isEmpty()) {
                return new Content(State.READ, List.of());
            }
        } catch (JsonParseException e) {
            refused = true;
        }
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.LENIENT);
            List<Entry> entries = object(reader);
            boolean twice = entries.stream().map(Entry::key).distinct().count() < entries.size();
            // A key written twice is told as such; anything else refused is a broken file.
            return reader.peek() != JsonToken.END_DOCUMENT || refused && !twice
                    ? BROKEN
                    : new Content(State.READ, withoutVersion(entries));
        }
    }

    /**
     * The save version is not a setting or a rule. A file from a newer version is not checked: it is not in use, and
     * the start already said so.
     */
    private static List<Entry> withoutVersion(List<Entry> entries) {
        List<Entry> marker = entries.stream()
                .filter(entry -> entry.key().equals(SettingFileFormat.KEY))
                .toList();
        if (marker.size() != 1 || marker.get(0).quoted()) {
            return entries;
        }
        Entry entry = marker.get(0);
        Optional<String> number = entry.value()
                .or(() -> entry.fields()
                        .filter(fields -> fields.size() == 1)
                        .flatMap(fields -> fields.getOrDefault("version", Optional.empty())));
        OptionalInt version = number.map(SettingFileFormat::versionOf).orElse(OptionalInt.empty());
        if (version.isEmpty()) {
            return entries;
        }
        return version.getAsInt() > SettingFileFormat.CURRENT
                ? List.of()
                : entries.stream().filter(other -> other != entry).toList();
    }

    private static List<Entry> object(JsonReader reader) throws IOException {
        List<Entry> entries = new ArrayList<>();
        reader.beginObject();
        while (reader.hasNext()) {
            String key = reader.nextName();
            Matcher line = LINE.matcher(reader.toString());
            int at = line.find() ? Integer.parseInt(line.group(1)) : 0;
            entries.add(entry(key, at, JsonParser.parseReader(reader)));
        }
        reader.endObject();
        return entries;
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
