package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.format.DateTimeParseException;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Set;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.model.snapshot.Snapshot;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SnapshotTemplates;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class JsonSnapshotTemplates implements SnapshotTemplates {

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String SUFFIX = ".cc-template.json";
    private static final String KIND = "controlcore-template";
    private static final int FORMAT = 1;
    private static final int MAX_BYTES = 1 << 20;
    private static final int MAX_VALUES = 5000;

    private final Path data;
    private final Log log;

    public JsonSnapshotTemplates(Path data, Log log) {
        this.data = data;
        this.log = log;
    }

    @Override
    public synchronized Result<String> write(Snapshot content) {
        JsonObject body =
                GSON.toJsonTree(JsonSnapshotStore.FileForm.of(content)).getAsJsonObject();
        JsonObject file = new JsonObject();
        file.addProperty("kind", KIND);
        file.addProperty("format", FORMAT);
        file.addProperty("api", ControlCoreApi.VERSION);
        file.addProperty("name", content.name());
        file.addProperty("sha256", sha256(body));
        file.add("content", body);
        String name = content.name() + SUFFIX;
        if (new JsonFile(data.resolve("exports").resolve(name), log, "template").replace(file, JsonObject.class)) {
            return Result.success(name);
        }
        return Result.failure(Error.failure("Snapshots.WriteFailed", "Could not write " + name));
    }

    @Override
    public synchronized Result<Read> read(String raw) {
        String text = raw == null ? "" : raw.strip();
        if (text.endsWith(SUFFIX)) {
            text = text.substring(0, text.length() - SUFFIX.length());
        }
        Result<String> valid = Snapshot.validName(text);
        if (valid.isFailure()) {
            return Result.failure(valid.error());
        }
        String name = valid.value();
        Path file = data.resolve("imports").resolve(name + SUFFIX);
        if (!Files.isRegularFile(file)) {
            return refuse(
                    "Snapshots.TemplateMissing",
                    "missing",
                    "There is no file {file} in the imports folder.",
                    name + SUFFIX);
        }
        try {
            if (Files.size(file) > MAX_BYTES) {
                return tooBig(name);
            }
            JsonObject whole = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), JsonObject.class);
            if (whole == null
                    || !whole.has("kind")
                    || !KIND.equals(whole.get("kind").getAsString())) {
                return notOne(name);
            }
            if (whole.get("format").getAsInt() > FORMAT) {
                return newer(name, whole.get("format").getAsInt(), FORMAT);
            }
            JsonObject body = whole.getAsJsonObject("content");
            if (values(body) > MAX_VALUES) {
                return tooBig(name);
            }
            if (!sha256(body).equals(whole.get("sha256").getAsString())) {
                return refuse("Snapshots.TemplateDamaged", "damaged", "The file {file} is damaged.", name + SUFFIX);
            }
            int format = body.get("format").getAsInt();
            if (format > Snapshot.FORMAT) {
                return newer(name, format, Snapshot.FORMAT);
            }
            return Result.success(new Read(
                    GSON.fromJson(body, JsonSnapshotStore.FileForm.class).toSnapshot(name), unknown(body)));
        } catch (IOException
                | JsonParseException
                | DateTimeParseException
                | IllegalArgumentException
                | IllegalStateException
                | ClassCastException
                | UnsupportedOperationException
                | NullPointerException e) {
            // Not the message: it quotes the file.
            log.warn("Could not read " + name + SUFFIX + ": " + e.getClass().getSimpleName());
            return notOne(name);
        }
    }

    private static int unknown(JsonObject body) {
        Set<String> known = Arrays.stream(JsonSnapshotStore.FileForm.class.getDeclaredFields())
                .filter(field -> !Modifier.isStatic(field.getModifiers()))
                .map(Field::getName)
                .collect(Collectors.toSet());
        int unknown =
                (int) body.keySet().stream().filter(key -> !known.contains(key)).count();
        if (body.has("parts")) {
            for (JsonElement part : body.getAsJsonArray("parts")) {
                if (Snapshot.Part.of(part.getAsString()).isEmpty()) {
                    unknown++;
                }
            }
        }
        return unknown;
    }

    private static int values(JsonElement element) {
        if (element.isJsonObject()) {
            return element.getAsJsonObject().asMap().values().stream()
                    .mapToInt(JsonSnapshotTemplates::values)
                    .sum();
        }
        if (element.isJsonArray()) {
            int sum = 0;
            for (JsonElement item : element.getAsJsonArray()) {
                sum += values(item);
            }
            return sum;
        }
        return 1;
    }

    private static String sha256(JsonObject body) {
        try {
            return HexFormat.of()
                    .formatHex(MessageDigest.getInstance("SHA-256")
                            .digest(body.toString().getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Result<Read> tooBig(String name) {
        return refuse("Snapshots.TemplateTooBig", "too_big", "The file {file} is too big.", name + SUFFIX);
    }

    private static Result<Read> notOne(String name) {
        return refuse(
                "Snapshots.TemplateNotOne", "not_one", "The file {file} is not a ControlCore template.", name + SUFFIX);
    }

    private static Result<Read> newer(String name, int format, int known) {
        return Result.failure(Error.validation(
                "Snapshots.TemplateNewer",
                Text.key(
                                "controlcore.errors.templates.newer",
                                "The file {file} is format {format}; this ControlCore reads up to {known}. Update it.")
                        .with("file", name + SUFFIX)
                        .with("format", format)
                        .with("known", known)));
    }

    private static Result<Read> refuse(String code, String key, String fallback, String file) {
        return Result.failure(Error.validation(
                code, Text.key("controlcore.errors.templates." + key, fallback).with("file", file)));
    }
}
