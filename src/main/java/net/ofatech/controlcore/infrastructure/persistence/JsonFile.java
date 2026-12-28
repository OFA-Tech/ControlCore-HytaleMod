package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.lang.reflect.Type;
import java.math.BigInteger;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

final class JsonFile {

    static final Gson GSON =
            new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private static final Gson AS_READ = GSON.newBuilder().serializeNulls().create();

    static final Type AS_READ_TYPE = new TypeToken<LinkedHashMap<String, JsonElement>>() {}.getType();

    private static final Pattern PLACE = Pattern.compile("line \\d+ column \\d+");

    private static final int COPIES_KEPT = 10;

    private final Path file;
    private final Log log;
    private final String contents;
    // What a damaged file costs until it is repaired. Null for a file that is moved aside and started empty.
    private final String untilRepaired;
    private volatile boolean readOnly;
    private volatile boolean toldReadOnly;
    private volatile Path keptAs;
    private final boolean versioned;
    private final boolean markerAsObject;
    private volatile OwnFiles.Newer newer;
    private volatile String refusal = "it could not be read at start";
    // What we last read or wrote, to notice an edit by hand.
    private byte[] known;
    private boolean copyFailed;
    private boolean deleteFailed;
    private final RepeatedFailure saves = new RepeatedFailure(System::nanoTime);

    JsonFile(Path file, Log log, String contents) {
        this(file, log, contents, null);
    }

    /** A file that is left where it is when damaged, so every start sees it until it is repaired. */
    JsonFile(Path file, Log log, String contents, String untilRepaired) {
        this(file, log, contents, untilRepaired, false, false);
    }

    /**
     * A file whose names are all settings or rules, so it can hold a save version beside them.
     *
     * @param versioned whether the file carries the version of {@link SettingFileFormat}
     * @param markerAsObject how the version is written, see {@link SettingFileFormat}
     */
    JsonFile(Path file, Log log, String contents, String untilRepaired, boolean versioned, boolean markerAsObject) {
        this.untilRepaired = untilRepaired;
        this.file = file;
        this.log = log;
        this.contents = contents;
        this.versioned = versioned;
        this.markerAsObject = markerAsObject;
    }

    Path path() {
        return file;
    }

    boolean writable() {
        return !readOnly;
    }

    Optional<OwnFiles.Problem> problem() {
        return readOnly || keptAs != null
                ? Optional.of(new OwnFiles.Problem(
                        file, readOnly ? Optional.empty() : Optional.of(keptAs), Optional.ofNullable(newer)))
                : Optional.empty();
    }

    <T> Optional<T> read(Type type) {
        if (Files.notExists(file)) {
            return Optional.empty();
        }
        String text;
        try {
            text = Files.readString(file);
            known = text.getBytes(StandardCharsets.UTF_8);
        } catch (CharacterCodingException e) {
            return broken(e);
        } catch (IOException e) {
            readOnly = true;
            log.error(
                    "Could not open " + contents + " in " + file + "; it is left untouched and changes to it are not"
                            + " saved until the server restarts"
                            + (untilRepaired == null ? "" : ". " + untilRepaired),
                    e);
            return Optional.empty();
        }
        try {
            Optional<T> parsed = Optional.ofNullable(GSON.fromJson(text, type));
            // Gson reads an empty file as nothing and [] as an empty map: for such a file both are damage.
            if (untilRepaired != null && !(GSON.fromJson(text, JsonElement.class) instanceof JsonObject)) {
                return broken(new JsonParseException("not an object"));
            }
            if (versioned && parsed.isPresent() && parsed.get() instanceof Map<?, ?> map) {
                return withoutVersion(parsed, map);
            }
            return parsed;
        } catch (JsonParseException e) {
            return broken(e);
        }
    }

    /** The version is taken out, so that what the store keeps and writes back holds only its own entries. */
    private <T> Optional<T> withoutVersion(Optional<T> parsed, Map<?, ?> map) {
        if (!map.containsKey(SettingFileFormat.KEY)) {
            return parsed;
        }
        OptionalInt found = SettingFileFormat.versionOf((JsonElement) map.remove(SettingFileFormat.KEY));
        if (found.isEmpty()) {
            return broken(new JsonParseException("the save version is not a whole number"));
        }
        if (found.getAsInt() <= SettingFileFormat.CURRENT) {
            return parsed;
        }
        readOnly = true;
        newer = new OwnFiles.Newer(found.getAsInt(), SettingFileFormat.CURRENT);
        refusal = "it was made by a newer version of ControlCore";
        log.error(
                contents + " in " + file + " was made by a newer version of ControlCore (save version "
                        + found.getAsInt() + ", this version reads up to " + SettingFileFormat.CURRENT
                        + "); it is left untouched and changes to it are not saved. Use the newer version again, or"
                        + " replace the file, and restart the server"
                        + (untilRepaired == null ? "" : ". " + untilRepaired),
                new IOException("NewerSaveVersion"));
        return Optional.empty();
    }

    private <T> Optional<T> broken(Exception e) {
        // A parse error's message quotes the file, which may hold a secret: only its kind and place are logged.
        String at = where(e);
        log.error(
                "Could not read " + contents + " from " + file + "; " + moveAside(),
                new IOException(e.getClass().getSimpleName() + at));
        return Optional.empty();
    }

    private static String where(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            Matcher place = PLACE.matcher(String.valueOf(cause.getMessage()));
            if (place.find()) {
                return " at " + place.group();
            }
        }
        return "";
    }

    private String moveAside() {
        if (untilRepaired != null) {
            readOnly = true;
            return "it is left untouched. " + untilRepaired;
        }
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
        if (!versioned) {
            return write(AS_READ, entries, AS_READ_TYPE, true);
        }
        Map<String, JsonElement> withVersion = new LinkedHashMap<>();
        withVersion.put(SettingFileFormat.KEY, SettingFileFormat.marker(markerAsObject));
        entries.forEach((name, value) -> {
            if (!name.equals(SettingFileFormat.KEY)) {
                withVersion.put(name, value);
            }
        });
        return write(AS_READ, withVersion, AS_READ_TYPE, true);
    }

    boolean write(Object value, Type type) {
        return write(GSON, value, type, true);
    }

    boolean write(Object value, Type type, Predicate<byte[]> acceptHandEdit) {
        return write(GSON, value, type, true, acceptHandEdit);
    }

    /** For a file an admin's own action replaces whole: there is no hand edit to keep. */
    boolean replace(Object value, Type type) {
        return write(GSON, value, type, false);
    }

    private synchronized boolean write(Gson gson, Object value, Type type, boolean keep) {
        return write(gson, value, type, keep, ignored -> true);
    }

    private synchronized boolean write(
            Gson gson, Object value, Type type, boolean keep, Predicate<byte[]> acceptHandEdit) {
        if (readOnly) {
            if (!toldReadOnly) {
                toldReadOnly = true;
                log.warn(file + " was not saved: " + refusal + "; fix the file and restart");
            }
            return false;
        }
        try {
            String json = escapeLoneSurrogates(gson.toJson(value, type));
            if (keep && !keepHandEdit(acceptHandEdit)) {
                SafeFile.failed(file);
                return false;
            }
            SafeFile.write(file, writer -> writer.write(json));
            known = json.getBytes(StandardCharsets.UTF_8);
            copyFailed = false;
            saves.succeeded();
            return true;
        } catch (IOException | RuntimeException e) {
            SafeFile.failed(file);
            saves.log(log, "Could not save " + contents + " to " + file, e);
            return false;
        }
    }

    /** A file changed since we last saw it is copied beside itself first; without the copy it is not saved over. */
    private boolean keepHandEdit(Predicate<byte[]> acceptHandEdit) {
        try {
            if (!Files.exists(file)) {
                return true;
            }
            byte[] now = Files.readAllBytes(file);
            if (Arrays.equals(now, known)) {
                return true;
            }
            if (!acceptHandEdit.test(now)) {
                readOnly = true;
                refusal = "the replacement file could not be read by this version";
                log.warn(file.getFileName() + " changed while the server ran; it is left untouched because " + refusal);
                return false;
            }
            String prefix = file.getFileName() + ".edited-";
            Optional<Path> same = copyOf(now, prefix);
            if (same.isPresent()) {
                known = now;
                log.warn(file.getFileName() + " was changed while the server ran; that version is already kept as "
                        + same.get().getFileName() + " and the file is saved over");
                return true;
            }
            String base = prefix + System.currentTimeMillis();
            Path copy = file.resolveSibling(base);
            for (int n = 1; Files.exists(copy); n++) {
                copy = file.resolveSibling(base + "-" + n);
            }
            Files.write(copy, now, StandardOpenOption.CREATE_NEW);
            known = now;
            log.warn(file.getFileName() + " was changed while the server ran; that version is kept as "
                    + copy.getFileName() + " and the file is saved over");
            dropOldCopies(copy, prefix);
            return true;
        } catch (IOException e) {
            if (!copyFailed) {
                copyFailed = true;
                log.error(
                        file.getFileName()
                                + " was changed while the server ran and could not be copied, so it is not saved until"
                                + " it can be",
                        e);
            }
            return false;
        }
    }

    /** Copies the file beside itself before something in it is removed. False, and nothing should be, when it cannot. */
    synchronized boolean keepCopyBeforeRemoval() {
        String prefix = file.getFileName() + ".before-removal-";
        try {
            byte[] now = Files.readAllBytes(file);
            if (copyOf(now, prefix).isEmpty()) {
                Path copy = file.resolveSibling(prefix + System.currentTimeMillis());
                for (int n = 1; Files.exists(copy); n++) {
                    copy = file.resolveSibling(prefix + System.currentTimeMillis() + "-" + n);
                }
                Files.write(copy, now, StandardOpenOption.CREATE_NEW);
                dropOldCopies(copy, prefix);
            }
            return true;
        } catch (IOException e) {
            saves.log(log, "Could not copy " + file + " before removing from it", e);
            return false;
        }
    }

    /** Deletes each kept hand edit that names one of these, whatever its case. False when one may remain. */
    synchronized boolean deleteCopies(List<String> names) {
        try {
            for (Path copy : editedCopies()) {
                // Byte for byte: a hand edit need not be valid text, and the names looked for are ASCII.
                String text =
                        new String(Files.readAllBytes(copy), StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
                if (names.stream().anyMatch(name -> text.contains(name.toLowerCase(Locale.ROOT)))) {
                    Files.delete(copy);
                }
            }
            return true;
        } catch (IOException e) {
            deleteFailed(e);
            return false;
        }
    }

    /** By the time in the copy's name, which is when it was made. */
    synchronized void deleteCopiesOlderThan(Duration age) {
        BigInteger oldest = BigInteger.valueOf(System.currentTimeMillis() - age.toMillis());
        Pattern ours = Pattern.compile(Pattern.quote(file.getFileName() + ".edited-") + "(\\d+)(?:-\\d+)?");
        try {
            for (Path copy : editedCopies()) {
                Matcher made = ours.matcher(copy.getFileName().toString());
                if (made.matches() && new BigInteger(made.group(1)).compareTo(oldest) < 0) {
                    Files.delete(copy);
                }
            }
        } catch (IOException e) {
            deleteFailed(e);
        }
    }

    private List<Path> editedCopies() throws IOException {
        Path folder = file.toAbsolutePath().getParent();
        if (Files.notExists(folder)) {
            return List.of();
        }
        String prefix = file.getFileName() + ".edited-";
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(path -> path.getFileName().toString().startsWith(prefix))
                    .toList();
        }
    }

    private void dropOldCopies(Path newest, String prefix) {
        Pattern ours = Pattern.compile(Pattern.quote(prefix) + "(\\d+)(?:-(\\d+))?");
        try (Stream<Path> files = Files.list(file.toAbsolutePath().getParent())) {
            List<Matcher> older = files.map(path -> path.getFileName().toString())
                    .filter(name -> !name.equals(newest.getFileName().toString()))
                    .map(ours::matcher)
                    .filter(Matcher::matches)
                    .sorted(Comparator.comparing((Matcher copy) -> new BigInteger(copy.group(1)))
                            .thenComparing(copy -> new BigInteger(Objects.requireNonNullElse(copy.group(2), "0"))))
                    .toList();
            for (Matcher old : older.subList(0, Math.max(0, older.size() - COPIES_KEPT + 1))) {
                try {
                    Files.delete(file.resolveSibling(old.group()));
                } catch (IOException e) {
                    deleteFailed(e);
                }
            }
        } catch (IOException e) {
            deleteFailed(e);
        }
    }

    private void deleteFailed(IOException e) {
        if (!deleteFailed) {
            deleteFailed = true;
            log.warn("Could not delete an old copy of " + file.getFileName() + " ("
                    + e.getClass().getSimpleName() + "); delete it by hand");
        }
    }

    private Optional<Path> copyOf(byte[] content, String prefix) throws IOException {
        try (Stream<Path> files = Files.list(file.toAbsolutePath().getParent())) {
            for (Path other : files.filter(
                            path -> path.getFileName().toString().startsWith(prefix) && Files.isRegularFile(path))
                    .toList()) {
                if (Files.size(other) == content.length && Arrays.equals(Files.readAllBytes(other), content)) {
                    return Optional.of(other);
                }
            }
        }
        return Optional.empty();
    }

    // A half character can come from an escape in a hand-edited file, and no encoder will write it.
    private static String escapeLoneSurrogates(String json) {
        StringBuilder out = new StringBuilder(json.length());
        json.codePoints().forEach(point -> {
            if (point >= Character.MIN_SURROGATE && point <= Character.MAX_SURROGATE) {
                out.append(String.format("\\u%04x", point));
            } else {
                out.appendCodePoint(point);
            }
        });
        return out.toString();
    }
}
