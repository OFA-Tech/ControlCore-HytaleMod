package net.ofatech.controlcore.domain.model.claim;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * What somebody who stands on a claim may know about it.
 *
 * @param name the claim's name
 * @param owner its owner; empty for land of the server
 * @param openToUse whether everybody may use blocks here
 * @param full the whole claim; empty for a player who is neither its owner, trusted there nor an admin
 * @since API 2.10.0
 */
public record ClaimInfo(String name, Optional<PlayerId> owner, boolean openToUse, Optional<Claim> full) {

    /** Creates the info. */
    public ClaimInfo {
        Guard.notNull(name, "name");
        Guard.notNull(owner, "owner");
        Guard.notNull(full, "full");
    }

    /**
     * What a reader gets of a claim.
     *
     * @param claim the claim
     * @param whole whether the reader may see all of it
     * @return the info
     */
    public static ClaimInfo of(Claim claim, boolean whole) {
        return new ClaimInfo(
                claim.name(), claim.owner(), claim.openToUse(), whole ? Optional.of(claim) : Optional.empty());
    }
}
