package net.ofatech.controlcore.domain.model.snapshot;

import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A snapshot file that was found but is not loaded, and is left as it is: it was saved by a newer ControlCore, or it
 * holds parts this one does not know. Loading it in part would lose the rest the next time it is saved.
 *
 * @param name the snapshot's name (the file name without {@code .json})
 * @param why what is wrong
 * @param detail the file's format number for {@link Why#NEWER_FORMAT}, the unknown part names (comma separated)
 *     for {@link Why#UNKNOWN_PART}
 */
public record RefusedSnapshot(String name, Why why, String detail) {

    public enum Why {
        NEWER_FORMAT,
        UNKNOWN_PART
    }

    public Text text() {
        return switch (why) {
            case NEWER_FORMAT ->
                Text.key(
                                "controlcore.errors.snapshots.newer_format",
                                "'{name}' was saved by a newer ControlCore (file format {format}; this one reads format"
                                        + " {supported}). It is not loaded and was left as it is. Update ControlCore,"
                                        + " or move the file out of the snapshots folder.")
                        .with("name", name, "format", detail, "supported", Snapshot.FORMAT);
            case UNKNOWN_PART ->
                Text.key(
                                "controlcore.errors.snapshots.file_unknown_part",
                                "'{name}' holds parts this ControlCore does not know ({parts}). It is not loaded and"
                                        + " was left as it is. Update ControlCore, or move the file out of the"
                                        + " snapshots folder.")
                        .with("name", name, "parts", detail);
        };
    }

    public String code() {
        return why == Why.NEWER_FORMAT ? "Snapshots.NewerFormat" : "Snapshots.FilePartUnknown";
    }
}
