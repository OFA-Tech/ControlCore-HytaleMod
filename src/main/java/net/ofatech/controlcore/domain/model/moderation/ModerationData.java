package net.ofatech.controlcore.domain.model.moderation;

import java.util.List;

/** Everything the moderation save file holds. */
public record ModerationData(List<StaffNote> notes) {

    public static final ModerationData EMPTY = new ModerationData(List.of());

    public ModerationData {
        notes = List.copyOf(notes);
    }
}
