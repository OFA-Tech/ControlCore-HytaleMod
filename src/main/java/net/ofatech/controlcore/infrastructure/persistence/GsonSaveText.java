package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import java.io.IOException;
import java.io.StringReader;
import java.util.Optional;
import java.util.regex.Pattern;
import net.ofatech.controlcore.domain.ports.config.SaveText;

public final class GsonSaveText implements SaveText {

    private static final String VERSION = "saveVersion";
    private static final String DATA = "data";
    private static final Pattern VERSION_NUMBER = Pattern.compile("[1-9][0-9]{0,8}");
    private static final Gson GSON =
            new GsonBuilder().serializeNulls().disableHtmlEscaping().create();

    @Override
    public String wrap(int version, String json) {
        return "{\"" + VERSION + "\": " + version + ", \"" + DATA + "\": " + json + "}";
    }

    @Override
    public Optional<Found> read(String text) {
        if (!isJson(text)) {
            return looksLikePlainText(text) ? Optional.of(new Found(0, text, false)) : Optional.empty();
        }
        JsonElement root = JsonParser.parseString(text);
        if (root.isJsonObject() && isWrapper(root.getAsJsonObject())) {
            JsonObject wrapper = root.getAsJsonObject();
            return Optional.of(new Found(wrapper.get(VERSION).getAsInt(), GSON.toJson(wrapper.get(DATA)), true));
        }
        return Optional.of(new Found(0, text, true));
    }

    @Override
    public boolean isJson(String text) {
        if (text == null) {
            return false;
        }
        try (JsonReader reader = new JsonReader(new StringReader(text))) {
            reader.setStrictness(Strictness.STRICT);
            reader.skipValue();
            return reader.peek() == JsonToken.END_DOCUMENT;
        } catch (IOException | IllegalStateException e) {
            return false;
        }
    }

    private static boolean isWrapper(JsonObject object) {
        if (object.size() != 2 || !object.has(VERSION) || !object.has(DATA)) {
            return false;
        }
        JsonElement version = object.get(VERSION);
        return version.isJsonPrimitive()
                && version.getAsJsonPrimitive().isNumber()
                && VERSION_NUMBER.matcher(version.getAsString()).matches();
    }

    private static boolean looksLikePlainText(String text) {
        String stripped = text.strip();
        return !stripped.isEmpty()
                && !stripped.startsWith("{")
                && !stripped.startsWith("[")
                && stripped.indexOf('\0') < 0;
    }
}
