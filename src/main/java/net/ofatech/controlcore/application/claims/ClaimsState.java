package net.ofatech.controlcore.application.claims;

import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.UnaryOperator;
import net.ofatech.controlcore.api.ClaimsApi.Problem;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.ports.config.ClaimFile.Land;

/** All claims at one moment. Never changed, so world threads read it without a lock. */
record ClaimsState(
        Map<String, Claim> claims,
        Map<ChunkSpot, Claim> chunks,
        Map<PlayerId, Integer> limits,
        Optional<Problem> problem) {

    static ClaimsState of(Land land, Optional<Problem> problem) {
        Map<String, Claim> claims = new LinkedHashMap<>();
        Map<ChunkSpot, Claim> chunks = new HashMap<>();
        land.claims().stream()
                .sorted(Comparator.comparing(Claim::created).thenComparing(Claim::id))
                .forEach(claim -> {
                    claims.put(claim.id(), claim);
                    // Only a file edited by hand has a chunk twice. The older claim keeps it.
                    claim.chunks().forEach(chunk -> chunks.putIfAbsent(chunk, claim));
                });
        return new ClaimsState(claims, chunks, land.limits(), problem);
    }

    Land land() {
        return new Land(List.copyOf(claims.values()), limits);
    }

    Land with(Claim claim) {
        return changed(next -> {
            next.put(claim.id(), claim);
            return next;
        });
    }

    Land without(String claimId) {
        return changed(next -> {
            next.remove(claimId);
            return next;
        });
    }

    private Land changed(UnaryOperator<Map<String, Claim>> change) {
        return new Land(List.copyOf(change.apply(new LinkedHashMap<>(claims)).values()), limits);
    }

    Land withLimit(PlayerId player, Optional<Integer> chunks) {
        Map<PlayerId, Integer> next = new HashMap<>(limits);
        chunks.ifPresentOrElse(limit -> next.put(player, limit), () -> next.remove(player));
        return new Land(List.copyOf(claims.values()), Map.copyOf(next));
    }

    List<Claim> of(PlayerId owner) {
        return claims.values().stream()
                .filter(claim -> claim.owner().equals(Optional.of(owner)))
                .toList();
    }
}
