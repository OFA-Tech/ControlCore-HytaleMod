package net.ofatech.controlcore.infrastructure.persistence;

import com.google.gson.Gson;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.ports.config.ClaimFile;

public record GsonClaimFile(Path path) implements ClaimFile {

    private static final Gson GSON = new Gson();

    // Boxed, so a number that is missing is a mistake and not 0.
    private record SavedChunk(Integer x, Integer z) {}

    private record SavedClaim(
            String id,
            String name,
            String owner,
            String world,
            List<SavedChunk> chunks,
            Map<String, Trust> trusted,
            boolean openToUse,
            String created) {}

    private record SavedLand(List<SavedClaim> claims, Map<String, Integer> limits) {}

    @Override
    public String write(Land land) {
        Map<String, Integer> limits = new TreeMap<>();
        land.limits().forEach((player, chunks) -> limits.put(player.toString(), chunks));
        return GSON.toJson(
                new SavedLand(land.claims().stream().map(GsonClaimFile::saved).toList(), limits));
    }

    @Override
    public Land read(String json) {
        SavedLand saved = Guard.notNull(GSON.fromJson(json, SavedLand.class), "claims");
        List<Claim> claims = Guard.notNull(saved.claims(), "claims").stream()
                .map(GsonClaimFile::claim)
                .toList();
        Set<String> ids = new HashSet<>();
        for (Claim claim : claims) {
            if (!ids.add(claim.id())) {
                throw new DomainException("two claims have the id " + claim.id());
            }
        }
        Map<PlayerId, Integer> limits = new HashMap<>();
        if (saved.limits() != null) {
            saved.limits().forEach((player, chunks) -> limits.put(player(player), Guard.notNull(chunks, "limit")));
        }
        return new Land(claims, Map.copyOf(limits));
    }

    @Override
    public String writeClaim(Claim claim) {
        return GSON.toJson(saved(claim));
    }

    @Override
    public Claim readClaim(String json) {
        return claim(GSON.fromJson(json, SavedClaim.class));
    }

    private static SavedClaim saved(Claim claim) {
        Map<String, Trust> trusted = new TreeMap<>();
        claim.trusted().forEach((player, trust) -> trusted.put(player.toString(), trust));
        return new SavedClaim(
                claim.id(),
                claim.name(),
                claim.owner().map(PlayerId::toString).orElse(null),
                claim.world(),
                claim.chunks().stream()
                        .sorted(Comparator.comparingInt(ChunkSpot::x).thenComparingInt(ChunkSpot::z))
                        .map(chunk -> new SavedChunk(chunk.x(), chunk.z()))
                        .toList(),
                trusted,
                claim.openToUse(),
                claim.created().toString());
    }

    private static Claim claim(SavedClaim saved) {
        Guard.notNull(saved, "claim");
        Map<PlayerId, Trust> trusted = new HashMap<>();
        if (saved.trusted() != null) {
            saved.trusted().forEach((player, trust) -> trusted.put(player(player), Guard.notNull(trust, "trust")));
        }
        return new Claim(
                saved.id(),
                saved.name(),
                Optional.ofNullable(saved.owner()).map(GsonClaimFile::player),
                saved.world(),
                Guard.notNull(saved.chunks(), "chunks").stream()
                        .map(chunk -> new ChunkSpot(
                                saved.world(), Guard.notNull(chunk.x(), "x"), Guard.notNull(chunk.z(), "z")))
                        .collect(Collectors.toSet()),
                trusted,
                saved.openToUse(),
                Instant.parse(Guard.notNull(saved.created(), "created")));
    }

    private static PlayerId player(String uuid) {
        return PlayerId.of(UUID.fromString(uuid));
    }
}
