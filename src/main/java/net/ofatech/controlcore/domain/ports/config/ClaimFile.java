package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.Claim;

/** Where land claims are kept, and how they are written as JSON. */
public interface ClaimFile {

    /**
     * Everything in the file.
     *
     * @param claims the claims
     * @param limits how many chunks a player may have, for those with a number of their own
     */
    record Land(List<Claim> claims, Map<PlayerId, Integer> limits) {

        public static final Land NONE = new Land(List.of(), Map.of());
    }

    Path path();

    String write(Land land);

    /** Throws a {@link RuntimeException} if any part cannot be used, so no land is left out without a word. */
    Land read(String json);

    String writeClaim(Claim claim);

    /** Throws a {@link RuntimeException} if the text is not a claim. */
    Claim readClaim(String json);
}
