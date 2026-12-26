package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.ModerationData.StepUse;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning;
import net.ofatech.controlcore.domain.model.moderation.PlayerWarning.StepStatus;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonModerationStore implements ModerationStore, OwnFile {

    static final int VERSION = 3;

    private static final Duration COPIES_KEPT_FOR = Duration.ofDays(365);

    private final JsonFile file;
    private final Log log;
    private boolean readable = true;

    public JsonModerationStore(Path file, Log log) {
        // A damaged file is left where it is, not moved aside: a copy would keep a player's notes after "forget".
        this.file = new JsonFile(
                file,
                log,
                "staff notes and other moderation records",
                "Until it is repaired, no moderation records are shown or written, and Forget player is refused");
        this.log = log;
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public synchronized boolean usable() {
        return readable();
    }

    @Override
    public synchronized boolean readable() {
        return readable && file.writable();
    }

    @Override
    public synchronized ModerationData load() {
        file.deleteCopiesOlderThan(COPIES_KEPT_FOR);
        Optional<FileForm> form = file.<FileForm>read(FileForm.class);
        if (form.isEmpty()) {
            return ModerationData.EMPTY;
        }
        if (form.get().version > VERSION) {
            readable = false;
            log.warn("The moderation file is from a newer ControlCore (version " + form.get().version
                    + "). It is left as it is and nothing is saved to it.");
            return ModerationData.EMPTY;
        }
        try {
            return decode(form.get());
        } catch (RuntimeException e) {
            readable = false;
            log.warn("The moderation file has an entry that cannot be read. It is left as it is and nothing is saved"
                    + " to it until it is repaired.");
            return ModerationData.EMPTY;
        }
    }

    private static ModerationData decode(FileForm saved) {
        if (saved == null
                || saved.version < 1
                || saved.version > VERSION
                || saved.notes == null
                || (saved.version >= VERSION
                        && (saved.warnings == null || saved.steps == null || saved.reports == null))
                || (saved.version == 2 && (saved.warnings == null || saved.steps == null))
                || (saved.version == 1 && (saved.warnings != null || saved.steps != null || saved.reports != null))) {
            throw new IllegalArgumentException("Invalid moderation file");
        }
        List<StaffNote> notes = new ArrayList<>();
        for (NoteForm note : saved.notes) {
            notes.add(new StaffNote(
                    Objects.requireNonNull(note.id),
                    Instant.parse(note.at),
                    PlayerId.of(UUID.fromString(note.player)),
                    Optional.ofNullable(note.staff).map(found -> PlayerId.of(UUID.fromString(found))),
                    Objects.requireNonNull(note.text)));
        }
        if (saved.version == 1) {
            return new ModerationData(notes);
        }
        List<PlayerWarning> warnings = saved.warnings.stream()
                .map(warning -> new PlayerWarning(
                        Objects.requireNonNull(warning.id),
                        Instant.parse(warning.at),
                        PlayerId.of(UUID.fromString(warning.player)),
                        Optional.ofNullable(warning.staff).map(found -> PlayerId.of(UUID.fromString(found))),
                        Objects.requireNonNull(warning.text),
                        Objects.requireNonNull(warning.step),
                        StepStatus.valueOf(warning.status)))
                .toList();
        List<StepUse> steps = saved.steps.stream()
                .map(step -> {
                    if (step.count < 1) {
                        throw new IllegalArgumentException("Invalid moderation step count");
                    }
                    return new StepUse(PlayerId.of(UUID.fromString(step.player)), step.count, Instant.parse(step.at));
                })
                .toList();
        List<PlayerReport> reports = saved.version == 1 || saved.reports == null
                ? List.of()
                : saved.reports.stream()
                        .map(report -> new PlayerReport(
                                Objects.requireNonNull(report.id),
                                Instant.parse(report.at),
                                PlayerId.of(UUID.fromString(report.reporter)),
                                PlayerId.of(UUID.fromString(report.reported)),
                                Objects.requireNonNull(report.reason),
                                Objects.requireNonNull(report.text),
                                ReportStatus.valueOf(report.status),
                                Optional.ofNullable(report.closedBy).map(found -> PlayerId.of(UUID.fromString(found))),
                                Optional.ofNullable(report.closedAt).map(Instant::parse),
                                report.lines == null
                                        ? List.of()
                                        : report.lines.stream()
                                                .map(line -> new PlayerReport.ReportLine(
                                                        PlayerId.of(UUID.fromString(line.player)),
                                                        Objects.requireNonNull(line.name),
                                                        Objects.requireNonNull(line.text),
                                                        Instant.parse(line.at)))
                                                .toList()))
                        .toList();
        return new ModerationData(notes, warnings, steps, reports);
    }

    private static boolean readableEdit(byte[] bytes) {
        try {
            String text = StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(ByteBuffer.wrap(bytes))
                    .toString();
            decode(JsonFile.GSON.fromJson(text, FileForm.class));
            return true;
        } catch (RuntimeException | CharacterCodingException invalid) {
            return false;
        }
    }

    @Override
    public synchronized boolean save(ModerationData data) {
        if (!usable()) {
            return false;
        }
        FileForm form = new FileForm();
        form.version = VERSION;
        form.notes = new ArrayList<>();
        for (StaffNote note : data.notes()) {
            NoteForm out = new NoteForm();
            out.id = note.id();
            out.at = note.at().toString();
            out.player = note.player().value().toString();
            out.staff = note.staff().map(id -> id.value().toString()).orElse(null);
            out.text = note.text();
            form.notes.add(out);
        }
        form.warnings = data.warnings().stream()
                .map(warning -> {
                    WarningForm out = new WarningForm();
                    out.id = warning.id();
                    out.at = warning.at().toString();
                    out.player = warning.player().value().toString();
                    out.staff = warning.staff().map(id -> id.value().toString()).orElse(null);
                    out.text = warning.reason();
                    out.step = warning.step();
                    out.status = warning.status().name();
                    return out;
                })
                .toList();
        form.reports = data.reports().stream()
                .map(report -> {
                    ReportForm out = new ReportForm();
                    out.id = report.id();
                    out.at = report.at().toString();
                    out.reporter = report.reporter().value().toString();
                    out.reported = report.reported().value().toString();
                    out.reason = report.reason();
                    out.text = report.text();
                    out.status = report.status().name();
                    out.closedBy =
                            report.closedBy().map(id -> id.value().toString()).orElse(null);
                    out.closedAt =
                            report.closedAt().map(instant -> instant.toString()).orElse(null);
                    out.lines = report.lines().stream()
                            .map(line -> {
                                LineForm lf = new LineForm();
                                lf.player = line.player().value().toString();
                                lf.name = line.name();
                                lf.text = line.text();
                                lf.at = line.at().toString();
                                return lf;
                            })
                            .toList();
                    return out;
                })
                .toList();
        form.steps = data.steps().stream()
                .map(step -> new StepForm(
                        step.player().value().toString(),
                        step.count(),
                        step.at().toString()))
                .toList();
        file.deleteCopiesOlderThan(COPIES_KEPT_FOR);
        return file.write(form, FileForm.class, JsonModerationStore::readableEdit);
    }

    @Override
    public synchronized boolean deleteCopies(Set<PlayerId> players) {
        return file.deleteCopies(
                players.stream().map(id -> id.value().toString()).toList());
    }

    private static final class FileForm {
        private int version;
        private List<NoteForm> notes;
        private List<WarningForm> warnings;
        private List<StepForm> steps;
        private List<ReportForm> reports;
    }

    private static final class NoteForm {
        private String id;
        private String at;
        private String player;
        private String staff;
        private String text;
    }

    private static final class WarningForm {
        private String id;
        private String at;
        private String player;
        private String staff;
        private String text;
        private String step;
        private String status;
    }

    private record StepForm(String player, int count, String at) {}

    private static final class ReportForm {
        private String id;
        private String at;
        private String reporter;
        private String reported;
        private String reason;
        private String text;
        private String status;
        private String closedBy;
        private String closedAt;
        private List<LineForm> lines;
    }

    private static final class LineForm {
        private String player;
        private String name;
        private String text;
        private String at;
    }
}
