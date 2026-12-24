package net.ofatech.controlcore.domain.model.claim;

import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Land that belongs to a player or to the server.
 *
 * @param id random, and never changes
 * @param name chosen by the owner
 * @param owner the player; empty for land of the server
 * @param world the world's name
 * @param chunks where it is, at least one
 * @param trusted players who may do more than a stranger
 * @param openToUse whether everybody may use blocks here, for a shop
 * @param created when it was made
 * @since API 2.10.0
 */
public record Claim(
        String id,
        String name,
        Optional<PlayerId> owner,
        String world,
        Set<ChunkSpot> chunks,
        Map<PlayerId, Trust> trusted,
        boolean openToUse,
        Instant created) {

    /** The longest name a claim can have. */
    public static final int MAX_NAME = 32;

    /**
     * Creates a claim.
     *
     * @throws DomainException if something is missing, the name is too long, or a chunk is in another world
     */
    public Claim {
        Guard.notBlank(id, "id");
        name = Guard.notBlank(name, "name").strip();
        Guard.notNull(owner, "owner");
        Guard.notBlank(world, "world");
        chunks = Set.copyOf(Guard.notNull(chunks, "chunks"));
        trusted = Map.copyOf(Guard.notNull(trusted, "trusted"));
        Guard.notNull(created, "created");
        if (!validName(name)) {
            throw new DomainException("the name of claim " + id + " is too long");
        }
        if (chunks.isEmpty()) {
            throw new DomainException("claim " + id + " has no chunk");
        }
        for (ChunkSpot chunk : chunks) {
            if (!chunk.world().equals(world)) {
                throw new DomainException("claim " + id + " has a chunk in another world");
            }
        }
    }

    /**
     * A new claim of one chunk, with nobody trusted.
     *
     * @param id its id
     * @param name its name
     * @param owner the player; empty for the server
     * @param first its chunk
     * @param created when it was made
     * @return the claim
     */
    public static Claim of(String id, String name, Optional<PlayerId> owner, ChunkSpot first, Instant created) {
        return new Claim(id, name, owner, first.world(), Set.of(first), Map.of(), false, created);
    }

    /**
     * Whether a claim can have this name.
     *
     * @param name the name
     * @return whether it is not blank and not too long
     */
    public static boolean validName(String name) {
        return name != null && !name.isBlank() && name.strip().length() <= MAX_NAME;
    }

    /**
     * The same claim with another name.
     *
     * @param newName the name
     * @return the claim
     */
    public Claim named(String newName) {
        return new Claim(id, newName, owner, world, chunks, trusted, openToUse, created);
    }

    /**
     * The same claim with another owner.
     *
     * @param newOwner the player; empty for the server
     * @return the claim
     */
    public Claim ownedBy(Optional<PlayerId> newOwner) {
        Map<PlayerId, Trust> others = new HashMap<>(trusted);
        newOwner.ifPresent(others::remove);
        return new Claim(id, name, newOwner, world, chunks, others, openToUse, created);
    }

    /**
     * The same claim with one chunk more.
     *
     * @param chunk the chunk
     * @return the claim
     */
    public Claim with(ChunkSpot chunk) {
        Set<ChunkSpot> more = new HashSet<>(chunks);
        more.add(chunk);
        return new Claim(id, name, owner, world, more, trusted, openToUse, created);
    }

    /**
     * The same claim with one chunk less.
     *
     * @param chunk the chunk
     * @return the claim
     */
    public Claim without(ChunkSpot chunk) {
        Set<ChunkSpot> fewer = new HashSet<>(chunks);
        fewer.remove(chunk);
        return new Claim(id, name, owner, world, fewer, trusted, openToUse, created);
    }

    /**
     * The same claim with other rights for one player.
     *
     * @param player the player
     * @param trust what they may do; empty for no more than a stranger
     * @return the claim
     */
    public Claim trusting(PlayerId player, Optional<Trust> trust) {
        Map<PlayerId, Trust> next = new HashMap<>(trusted);
        trust.ifPresentOrElse(may -> next.put(player, may), () -> next.remove(player));
        return new Claim(id, name, owner, world, chunks, next, openToUse, created);
    }

    /**
     * The same claim, open to use or not.
     *
     * @param open whether everybody may use blocks here
     * @return the claim
     */
    public Claim open(boolean open) {
        return new Claim(id, name, owner, world, chunks, trusted, open, created);
    }
}
