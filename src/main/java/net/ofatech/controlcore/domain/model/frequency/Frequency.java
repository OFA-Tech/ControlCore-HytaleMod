package net.ofatech.controlcore.domain.model.frequency;

import java.time.Instant;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * A channel that teleporters, signals or storage of any mod can share. It says nothing about what is sent.
 *
 * @param id never used for another one, though an admin can bring a deleted one back; save this in a
 *     block, because the name can change
 * @param owner the player who made it
 * @param name what the owner calls it
 * @param isPublic whether everybody sees and uses it; a private one is for its owner and admins
 * @param created when it was made
 * @since API 2.10.0
 */
public record Frequency(String id, PlayerId owner, String name, boolean isPublic, Instant created) {

    /** The longest name. */
    public static final int MAX_NAME = 32;

    /** Checks the values. */
    public Frequency {
        Guard.notBlank(id, "id");
        Guard.notNull(owner, "owner");
        Guard.notBlank(name, "name");
        Guard.notNull(created, "created");
    }

    /**
     * The same frequency with another name.
     *
     * @param newName the name
     * @return the frequency
     */
    public Frequency named(String newName) {
        return new Frequency(id, owner, newName, isPublic, created);
    }

    /**
     * The same frequency, public or private.
     *
     * @param open whether everybody may use it
     * @return the frequency
     */
    public Frequency open(boolean open) {
        return new Frequency(id, owner, name, open, created);
    }
}
