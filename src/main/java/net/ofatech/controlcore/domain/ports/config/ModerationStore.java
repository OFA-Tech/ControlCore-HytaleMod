package net.ofatech.controlcore.domain.ports.config;

import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;

public interface ModerationStore {

    ModerationData load();

    /** False after the file could not be read or is from a newer version; then nothing is written over it. */
    boolean usable();

    /** False when what {@link #load} returned is not what the file holds: it could not be read, or is from a newer version. */
    boolean readable();

    boolean save(ModerationData data);

    /** Deletes every kept hand edit of the file that names one of these players. False when one could not be. */
    boolean deleteCopies(Set<PlayerId> players);
}
