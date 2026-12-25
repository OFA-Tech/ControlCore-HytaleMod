package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonIOException;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

final class JsonFile {

    private static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final Gson AS_READ = GSON.newBuilder().serializeNulls().create();

    static final Type AS_READ_TYPE = new TypeToken<LinkedHashMap<String, JsonElement>>() {}.getType();

    private final Path file;
    private final Log log;
    private final String contents;
    private volatile boolean readOnly;
    private volatile boolean toldReadOnly;
    private volatile Path keptAs;

    JsonFile(Path file, Log log, String contents) {
        this.file = file;
        this.log = log;
        this.contents = contents;
    }

    Path path() {
        return file;
    }

    boolean writable() {
        return !readOnly;
    }

    Optional<OwnFiles.Problem> problem() {
        return readOnly || keptAs != null
                ? Optional.of(new OwnFiles.Problem(file, readOnly ? Optional.empty() : Optional.of(keptAs)))
                : Optional.empty();
    }

    <T> Optional<T> read(Type type) {
        if (!Files.exists(file)) {
            return Optional.empty();
        }
        String text;
        try {
            text = Files.readString(file);
        } catch (CharacterCodingException e) {
            return broken(e);
        } catch (IOException e) {
            readOnly = true;
            log.error(
                    "Could not open " + contents + " in " + file + "; it is left untouched and changes to it are not"
                            + " saved until the server restarts",
                    e);
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(GSON.fromJson(text, type));
        } catch (JsonParseException e) {
            return broken(e);
        }
    }

    private <T> Optional<T> broken(Exception e) {
        log.error("Could not read " + contents + " from " + file + "; " + moveAside(), e);
        return Optional.empty();
    }

    private String moveAside() {
        try {
            keptAs = SafeFile.moveAside(file);
            return "moved it to " + keptAs + " and starting empty";
        } catch (IOException e) {
            readOnly = true;
            return "could not move it aside (" + e.getMessage() + "); starting empty, and changes to it are not saved"
                    + " until the file is fixed and the server restarted";
        }
    }

    /** Writes what was read back as it was: a null stays in the file. */
    boolean writeAsRead(Map<String, JsonElement> entries) {
        return write(AS_READ, entries, AS_READ_TYPE);
    }

    boolean write(Object value, Type type) {
        return write(GSON, value, type);
    }

    private boolean write(Gson gson, Object value, Type type) {
        if (readOnly) {
            if (!toldReadOnly) {
                toldReadOnly = true;
                log.warn(file + " was not saved: it could not be read at start; fix the file and restart");
            }
            return false;
        }
        try {
            SafeFile.write(file, writer -> gson.toJson(value, type, writer));
            return true;
        } catch (IOException | JsonIOException e) {
            log.error("Could not save " + contents + " to " + file, e);
            return false;
        }
    }
}
