package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.model.moderation.StaffNote;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonModerationStore implements ModerationStore, OwnFile {

    static final int VERSION = 1;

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
                "Until it is repaired, no notes are shown or written, and Forget player is refused");
        this.log = log;
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public boolean usable() {
        return readable && file.writable();
    }

    @Override
    public boolean readable() {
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
            List<StaffNote> notes = new ArrayList<>();
            for (NoteForm note : form.get().notes == null ? List.<NoteForm>of() : form.get().notes) {
                notes.add(new StaffNote(
                        note.id,
                        Instant.parse(note.at),
                        PlayerId.of(UUID.fromString(note.player)),
                        Optional.ofNullable(note.staff).map(found -> PlayerId.of(UUID.fromString(found))),
                        note.text));
            }
            return new ModerationData(notes);
        } catch (RuntimeException e) {
            readable = false;
            log.warn("The moderation file has an entry that cannot be read. It is left as it is and nothing is saved"
                    + " to it until it is repaired.");
            return ModerationData.EMPTY;
        }
    }

    @Override
    public synchronized boolean save(ModerationData data) {
        if (!readable) {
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
        file.deleteCopiesOlderThan(COPIES_KEPT_FOR);
        return file.write(form, FileForm.class);
    }

    @Override
    public synchronized boolean deleteCopies(Set<PlayerId> players) {
        return file.deleteCopies(
                players.stream().map(id -> id.value().toString()).toList());
    }

    private static final class FileForm {
        private int version;
        private List<NoteForm> notes;
    }

    private static final class NoteForm {
        private String id;
        private String at;
        private String player;
        private String staff;
        private String text;
    }
}
