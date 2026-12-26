package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Land claims. Strangers cannot build in a claim or use its blocks. A claim does not cover fighting, creatures, items on
 * the ground, fire, flowing liquids or falling blocks. Get it with {@link ControlCoreApi#claims()}.
 *
 * <p>The API acts with full rights. {@link #actingFor(PlayerId)} gives the same API with a player's rights: always use it
 * for something a player asked for. Every change is in History, and {@link
 * net.ofatech.controlcore.domain.event.ClaimChanged} is sent after it.
 *
 * <p>Errors: {@code Claims.Unknown}, {@code Claims.Forbidden}, {@code Claims.Taken}, {@code Claims.ChunkLimit}, {@code
 * Claims.ClaimLimit}, {@code Claims.WorldClosed}, {@code Claims.OtherWorld}, {@code Claims.LastChunk}, {@code
 * Claims.BadName}, {@code Claims.BadLimit}, {@code Claims.Off} while player claims are turned off, {@code
 * Claims.Unreadable} while {@link #problem()} is not empty, and those of {@link Save#write(String)}.
 *
 * @since API 2.10.0
 */
public interface ClaimsApi {

    /** Why claims cannot be changed right now. */
    enum Problem {
        /** The file cannot be read. The last copy that could be read goes on protecting the land. */
        USING_COPY,
        /** Neither the file nor the copy can be read, so nobody knows which land is claimed. */
        NOTHING_READABLE
    }

    /**
     * The same API with one player's rights. Players change their own claims, admins all of them. A normal player gets only
     * the claims they own or are trusted in, and asks only about themselves.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    ClaimsApi actingFor(PlayerId player);

    /**
     * Every claim this API may see.
     *
     * @return the claims, the oldest first
     */
    List<Claim> all();

    /**
     * The claims of one player that this API may see.
     *
     * @param owner the owner
     * @return the claims, the oldest first
     */
    List<Claim> of(PlayerId owner);

    /**
     * One claim.
     *
     * @param claimId its id
     * @return the claim; empty if there is none or this API may not see it
     */
    Optional<Claim> find(String claimId);

    /**
     * Whose land a block is on. Claims of players are left out while they are turned off. It tells any mod the name and
     * owner of the claim at that spot, so a mod can map claims by asking spot by spot.
     *
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return what may be known about the claim; empty if nobody claimed the land
     */
    Optional<ClaimInfo> at(String world, int blockX, int blockZ);

    /**
     * Whether a player may build and break here by hand. For a machine, a power or the weather this is not enough.
     *
     * @param player the player
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return whether they may; {@code false} if this API may not ask about that player
     */
    boolean mayBuild(PlayerId player, String world, int blockX, int blockZ);

    /**
     * {@link #mayBuild} for a machine that works in a player's name: the player's admin mode does not count, so it never
     * widens what the machine reaches. Ownership, trust and {@link ClaimFriends} count as they do there, and the answer
     * is the same as {@code mayBuild}'s in every other case, including {@code true} while {@link #problem()} is
     * {@link Problem#NOTHING_READABLE}.
     *
     * @param player the player
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return whether they may; {@code false} if this API may not ask about that player
     * @since API 2.14.0
     */
    boolean mayBuildWithoutAdminMode(PlayerId player, String world, int blockX, int blockZ);

    /**
     * Whether a player may use chests, doors and other blocks here.
     *
     * @param player the player
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return whether they may; {@code false} if this API may not ask about that player
     */
    boolean mayUse(PlayerId player, String world, int blockX, int blockZ);

    /**
     * What {@link #mayUse} would answer if {@link PlayerAct#CLAIM_TRUST} were stopped for this player, whether it is now
     * or not: yes on land nobody claimed, in the player's own claim and in a claim open to use, and no where only the
     * trust list or {@link ClaimFriends} would let them in. An admin with admin mode on gets yes. It asks no guard. Who
     * may ask, and the answer while {@link #problem()} is {@link Problem#NOTHING_READABLE}, are the same as for
     * {@code mayUse}. A mod can use it before it stops a player, so it does not start something that trust alone would
     * allow.
     *
     * @param player the player
     * @param world the world's name
     * @param blockX the block's x
     * @param blockZ the block's z
     * @return whether they would; {@code false} if this API may not ask about that player
     * @since API 2.14.0
     */
    boolean mayUseWithoutTrust(PlayerId player, String world, int blockX, int blockZ);

    /**
     * Claims land for a player.
     *
     * @param owner the owner
     * @param name the claim's name, up to {@value Claim#MAX_NAME} letters; line breaks and hidden characters are refused
     * @param first its first chunk
     * @return the claim, or why not
     */
    Result<Claim> create(PlayerId owner, String name, ChunkSpot first);

    /**
     * Claims land for the server, such as spawn. Admins only. It has no limit.
     *
     * @param name the claim's name
     * @param first its first chunk
     * @return the claim, or why not
     */
    Result<Claim> createServer(String name, ChunkSpot first);

    /**
     * Adds a chunk to a claim.
     *
     * @param claimId the claim
     * @param chunk a chunk in the same world that nobody claimed
     * @return the claim, or why not
     */
    Result<Claim> addChunk(String claimId, ChunkSpot chunk);

    /**
     * Gives a chunk up. The last one goes with {@link #delete(String)}.
     *
     * @param claimId the claim
     * @param chunk the chunk
     * @return the claim, or why not
     */
    Result<Claim> removeChunk(String claimId, ChunkSpot chunk);

    /**
     * Gives a claim another name.
     *
     * @param claimId the claim
     * @param name the name
     * @return the claim, or why not
     */
    Result<Claim> rename(String claimId, String name);

    /**
     * Lets a player do more in a claim, or changes what they may do.
     *
     * @param claimId the claim
     * @param player the player
     * @param trust what they may do
     * @return the claim, or why not
     */
    Result<Claim> trust(String claimId, PlayerId player, Trust trust);

    /**
     * Makes a player a stranger in a claim again.
     *
     * @param claimId the claim
     * @param player the player
     * @return the claim, or why not
     */
    Result<Claim> untrust(String claimId, PlayerId player);

    /**
     * Lets everybody use the blocks in a claim, or not.
     *
     * @param claimId the claim
     * @param open whether everybody may
     * @return the claim, or why not
     */
    Result<Claim> setOpenToUse(String claimId, boolean open);

    /**
     * Gives a claim to another player. Admins only. The new owner's limits are not checked.
     *
     * @param claimId the claim
     * @param newOwner the new owner
     * @return the claim, or why not
     */
    Result<Claim> transfer(String claimId, PlayerId newOwner);

    /**
     * Deletes a claim.
     *
     * @param claimId the claim
     * @return success, or why not
     */
    Result<Void> delete(String claimId);

    /**
     * How many chunks a player may have in all their claims.
     *
     * @param player the player
     * @return the number; 0 if this API may not ask about that player
     */
    int limit(PlayerId player);

    /**
     * Gives one player a number of their own. Admins only. A lower one takes no land away.
     *
     * @param player the player
     * @param chunks the number, 0 or more
     * @return success, or why not
     */
    Result<Void> setLimit(PlayerId player, int chunks);

    /**
     * Gives a player the server's normal number again. Admins only.
     *
     * @param player the player
     * @return success, or why not
     */
    Result<Void> resetLimit(PlayerId player);

    /**
     * Lets an admin build in everybody's claims, until it is turned off or they join again.
     *
     * @param admin the admin; when acting for a player, only that player
     * @param on whether they may
     * @return success, or {@code Claims.Forbidden}
     */
    Result<Void> setAdminMode(PlayerId admin, boolean on);

    /**
     * Why claims cannot be changed right now.
     *
     * @return the problem; empty if all is well
     */
    Optional<Problem> problem();

    /**
     * Goes on with what could still be read: the copy, or an empty list if there is no readable copy. Admins only. The file
     * that could not be read is kept.
     *
     * @return success, or why not
     */
    Result<Void> acceptWhatIsLeft();
}
