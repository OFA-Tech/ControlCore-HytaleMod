package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.SeekableByteChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.YearMonth;
import java.time.ZoneOffset;
import java.time.format.DateTimeParseException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.ChangeLogStore;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonLinesChangeLog implements ChangeLogStore {

    private static final Gson GSON = new Gson();
    private static final String SUFFIX = ".jsonl";
    static final int MAX_WAITING = 1000;

    private final Path folder;
    private final Log log;
    private final Appender appender;
    private final Deque<ChangeRecord> waiting = new ArrayDeque<>();
    private final Set<Path> touched = new HashSet<>();
    private final Set<Path> uncleared = new HashSet<>();
    private boolean dropped;
    private boolean retrying;

    public JsonLinesChangeLog(Path folder, Log log) {
        this(
                folder,
                log,
                (file, bytes) -> Files.write(file, bytes, StandardOpenOption.CREATE, StandardOpenOption.APPEND));
    }

    JsonLinesChangeLog(Path folder, Log log, Appender appender) {
        this.folder = folder;
        this.log = log;
        this.appender = appender;
    }

    interface Appender {
        void append(Path file, byte[] bytes) throws IOException;
    }

    @Override
    public synchronized List<ChangeRecord> since(Instant from) {
        YearMonth first = month(from);
        List<ChangeRecord> records = new ArrayList<>();
        for (Path file : files()) {
            Optional<YearMonth> month = monthOf(file);
            if (month.isEmpty() || month.get().isBefore(first)) {
                continue;
            }
            readInto(file, from, records);
        }
        records.sort((a, b) -> Long.compare(a.id(), b.id()));
        return records;
    }

    @Override
    public synchronized void append(ChangeRecord record) {
        waiting.add(record);
        if (waiting.size() > MAX_WAITING) {
            waiting.removeFirst();
            retrying = false;
            if (!dropped) {
                dropped = true;
                log.warn("Too many change history lines are waiting to be written; the oldest are being dropped.");
            }
        }
        flush();
    }

    @Override
    public synchronized void flush() {
        while (!waiting.isEmpty()) {
            ChangeRecord record = waiting.getFirst();
            Path file = fileOf(record);
            touched.add(file);
            try {
                write(file, GSON.toJson(Line.of(record)));
            } catch (IOException e) {
                retrying = true;
                SafeFile.failed(file);
                log.error(
                        "Could not add change #" + record.id() + " to " + file + ". " + waiting.size()
                                + " line(s) wait in memory and are lost if the server stops before they are written",
                        e);
                return;
            }
            waiting.removeFirst();
            retrying = false;
        }
        settle();
    }

    private void write(Path file, String json) throws IOException {
        Files.createDirectories(folder);
        // The write that failed may have reached the disk anyway.
        if (retrying && Files.exists(file) && lines(file).contains(bytes(json))) {
            return;
        }
        String start = endsMidLine(file) ? "\n" : "";
        appender.append(file, (start + json + "\n").getBytes(StandardCharsets.UTF_8));
    }

    private static boolean endsMidLine(Path file) throws IOException {
        if (!Files.exists(file) || Files.size(file) == 0) {
            return false;
        }
        try (SeekableByteChannel channel = Files.newByteChannel(file)) {
            ByteBuffer last = ByteBuffer.allocate(1);
            channel.position(channel.size() - 1).read(last);
            return last.get(0) != '\n';
        }
    }

    // One char per byte, so a line cut inside a letter spoils only itself and is rewritten as it was.
    private static List<String> lines(Path file) throws IOException {
        return new String(Files.readAllBytes(file), StandardCharsets.ISO_8859_1)
                .lines()
                .toList();
    }

    private static String bytes(String text) {
        return new String(text.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1);
    }

    private static String text(String bytes) {
        return new String(bytes.getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
    }

    /** Takes the warnings back once nothing is owed to any file. A dropped line is owed until restart. */
    private void settle() {
        if (waiting.isEmpty() && !dropped) {
            touched.stream().filter(file -> !uncleared.contains(file)).forEach(SafeFile::written);
            touched.clear();
        }
    }

    private void cleared(Path file) {
        uncleared.remove(file);
        touched.add(file);
    }

    private void notCleared(Path file) {
        uncleared.add(file);
        SafeFile.failed(file);
    }

    private void forget(Predicate<ChangeRecord> gone) {
        ChangeRecord head = waiting.peekFirst();
        waiting.removeIf(gone);
        if (waiting.peekFirst() != head) {
            retrying = false;
        }
        settle();
    }

    private Path fileOf(ChangeRecord record) {
        return folder.resolve(month(record.at()) + SUFFIX);
    }

    @Override
    public synchronized void deleteBefore(Instant before) {
        YearMonth keep = month(before);
        for (Path file : files()) {
            Optional<YearMonth> month = monthOf(file);
            if (month.isPresent() && month.get().isBefore(keep)) {
                try {
                    Files.deleteIfExists(file);
                    log.info("Deleted old change history " + file.getFileName());
                    cleared(file);
                } catch (IOException e) {
                    notCleared(file);
                    log.warn("Could not delete old change history " + file + ": " + e.getMessage());
                }
            }
        }
        forget(record -> month(record.at()).isBefore(keep));
    }

    @Override
    public synchronized Removed deleteRecordsBefore(Instant before) {
        // First, so a line that is both on disk and waiting is counted once.
        flush();
        int removed = 0;
        int ofMods = 0;
        for (Path file : files()) {
            List<String> lines;
            try {
                lines = lines(file);
            } catch (IOException e) {
                log.error("Could not read change history " + file, e);
                notCleared(file);
                continue;
            }
            List<String> kept = new ArrayList<>();
            for (String text : lines) {
                if (text.isBlank()) {
                    continue;
                }
                Instant at = null;
                Line line = null;
                try {
                    line = GSON.fromJson(text(text), Line.class);
                    at = line == null || line.at == null ? null : Instant.parse(line.at);
                } catch (JsonParseException | DateTimeParseException e) {
                    at = null;
                }
                if (at != null && at.isBefore(before)) {
                    removed++;
                    ofMods += line.mod == null ? 0 : 1;
                } else {
                    kept.add(text);
                }
            }
            try {
                if (kept.isEmpty()) {
                    Files.deleteIfExists(file);
                } else if (kept.size() != lines.size()) {
                    Path temp = file.resolveSibling(file.getFileName() + ".tmp");
                    Files.write(temp, kept, StandardCharsets.ISO_8859_1);
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                }
                cleared(file);
            } catch (IOException e) {
                notCleared(file);
                log.error("Could not clear change history in " + file, e);
            }
        }
        List<ChangeRecord> unwritten =
                waiting.stream().filter(record -> record.at().isBefore(before)).toList();
        forget(unwritten::contains);
        removed += unwritten.size();
        ofMods += (int)
                unwritten.stream().filter(record -> record.mod().isPresent()).count();
        return new Removed(removed, ofMods);
    }

    private void readInto(Path file, Instant from, List<ChangeRecord> records) {
        List<String> lines;
        try {
            lines = lines(file);
        } catch (IOException e) {
            log.error("Could not read change history " + file, e);
            return;
        }
        int skipped = 0;
        for (String text : lines) {
            if (text.isBlank()) {
                continue;
            }
            try {
                Optional<ChangeRecord> record =
                        GSON.fromJson(text(text), Line.class).toRecord();
                if (record.isEmpty()) {
                    skipped++;
                } else if (!record.get().at().isBefore(from)) {
                    records.add(record.get());
                }
            } catch (JsonParseException | IllegalArgumentException | DateTimeParseException e) {
                skipped++;
            }
        }
        if (skipped > 0) {
            log.warn("Skipped " + skipped + " unreadable line(s) in " + file);
        }
    }

    private List<Path> files() {
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(folder)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(folder, "*" + SUFFIX)) {
            stream.forEach(files::add);
        } catch (IOException e) {
            log.error("Could not list change history in " + folder, e);
        }
        files.sort(null);
        return files;
    }

    private static Optional<YearMonth> monthOf(Path file) {
        String name = file.getFileName().toString();
        try {
            return Optional.of(YearMonth.parse(name.substring(0, name.length() - SUFFIX.length())));
        } catch (DateTimeParseException | StringIndexOutOfBoundsException e) {
            return Optional.empty();
        }
    }

    private static YearMonth month(Instant at) {
        return YearMonth.from(at.atZone(ZoneOffset.UTC));
    }

    private static final class Line {
        private long id;
        private String at;
        private String player;
        private String by;
        private String source;
        private String kind;
        private String target;
        private String before;
        private String after;
        private boolean restart;
        private long undoes;
        private String undo;
        private String mod;
        private String textKey;
        private String text;
        private Map<String, String> textParams;
        private boolean adminOnly;

        static Line of(ChangeRecord record) {
            Line line = new Line();
            line.id = record.id();
            line.at = record.at().toString();
            line.player =
                    record.actor().player().map(id -> id.value().toString()).orElse(null);
            line.by = record.actor().name();
            line.source = record.source().name();
            line.kind = record.kind().name();
            line.target = record.target();
            line.before = record.oldValue();
            line.after = record.newValue();
            line.restart = record.restart();
            line.undoes = record.undoes();
            record.mod().ifPresent(entry -> {
                line.mod = entry.modId();
                line.textKey = entry.what().key().orElse(null);
                line.text = entry.what().fallback();
                line.undo = entry.undo().orElse(null);
                line.textParams = entry.what().params();
                line.adminOnly = entry.adminOnly();
            });
            return line;
        }

        Optional<ChangeRecord> toRecord() {
            if (id <= 0 || at == null || source == null || kind == null || target == null) {
                return Optional.empty();
            }
            ChangeRecord.Kind what = ChangeRecord.Kind.valueOf(kind);
            if (what == ChangeRecord.Kind.MOD_ACTION && (mod == null || text == null)) {
                return Optional.empty();
            }
            Optional<ModEntry> entry = Optional.ofNullable(mod)
                    .map(id -> new ModEntry(
                            id,
                            new Text(Optional.ofNullable(textKey), text, textParams == null ? Map.of() : textParams),
                            adminOnly,
                            Optional.ofNullable(undo)));
            Optional<PlayerId> who = Optional.ofNullable(player).map(text -> PlayerId.of(UUID.fromString(text)));
            return Optional.of(new ChangeRecord(
                    id,
                    Instant.parse(at),
                    new ChangeRecord.Actor(who, by),
                    ChangeRecord.Source.valueOf(source),
                    what,
                    target,
                    before,
                    after,
                    restart,
                    undoes,
                    entry));
        }
    }
}
