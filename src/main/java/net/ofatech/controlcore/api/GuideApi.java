package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The Guide: chapters that mods add, read by players in the hub. The mod decides what a player has unlocked, by telling
 * ControlCore with {@link #unlock}; ControlCore never calls mod code while a page is drawn.
 *
 * <p>Ids and unlock keys are {@code modId:key}, lower case, at most 64 characters. A mod may only register chapters and
 * entries whose id starts with its own id. Limits: per mod 20 chapters, 500 entries and 1,000 unlock keys per player;
 * 40 parts per entry; 100 chapters and 2,000 entries for all mods together; 32 bookmarks per player. A change that goes
 * over a limit is refused with a failure, and ControlCore logs it once so an admin sees it on the Health page.
 *
 * <p>Admins can switch one mod's chapters off in the setting {@code controlcore:guide-off-mods}; a switched-off mod's
 * chapters and entries are then not listed and not found, and the keys and bookmarks stay saved.
 *
 * @since API 2.16.0
 */
public interface GuideApi {

    /**
     * Limits every call to what this player may do. Reading and bookmarks are for oneself ({@link #unlocked} also for an
     * admin who reads another player); {@link #register}, {@link #unregister}, {@link #unlock} and {@link #lock} are for
     * admins. A call that is not allowed fails with {@code Guide.Forbidden}, or, for a read, shows nothing.
     *
     * @param player the player who acts
     * @return a handle that asks the player's rights at every call
     */
    GuideApi actingFor(PlayerId player);

    /**
     * Adds a chapter, or replaces the chapter with the same id.
     *
     * @param modId the mod; the chapter's id and every entry's id must start with it
     * @param chapter the chapter
     * @return success, or a failure with the code {@code Guide.WrongMod}, {@code Guide.DuplicateEntry},
     *     {@code Guide.TooManyParts}, {@code Guide.TooManyChapters}, {@code Guide.TooManyEntries},
     *     {@code Guide.TooManyChaptersInAll} or {@code Guide.TooManyEntriesInAll}
     */
    Result<Void> register(String modId, GuideChapter chapter);

    /**
     * Takes a chapter away.
     *
     * @param modId the mod that registered it
     * @param chapterId the chapter's id
     * @return success, or a failure with the code {@code Guide.WrongMod} or {@code Guide.NotFound}
     */
    Result<Void> unregister(String modId, String chapterId);

    /**
     * The chapters, in order, without those of a mod an admin switched off.
     *
     * @return a copy of the chapters
     */
    List<GuideChapter> chapters();

    /**
     * One entry.
     *
     * @param id the entry's id
     * @return the entry, or empty when it is not registered or its mod is switched off
     */
    Optional<GuideEntry> entry(String id);

    /**
     * Gives a player a key. The change counts in memory at once and many changes become one write; it may be called from
     * any thread, for a player who is not online, many times a second. Nothing happens, and no event is told, when the
     * player already has the key.
     *
     * @param player the player
     * @param key the key, {@code modId:key}
     * @return success, or a failure with the code {@code Guide.InvalidKey}, {@code Guide.TooManyUnlocks} or
     *     {@code Saves.Protected}
     */
    Result<Void> unlock(PlayerId player, String key);

    /**
     * Takes a key away from a player. Nothing happens when the player does not have it.
     *
     * @param player the player
     * @param key the key, {@code modId:key}
     * @return success, or a failure with the code {@code Guide.InvalidKey} or {@code Saves.Protected}
     */
    Result<Void> lock(PlayerId player, String key);

    /**
     * Every key a player has saved, also those of a mod that has no chapter now.
     *
     * @param player the player
     * @return a copy of the keys
     */
    Set<String> unlocked(PlayerId player);

    /**
     * Searches what a player can read now: the titles of entries and the text of parts they have unlocked, never a
     * locked title, a locked part or a hint. The words are matched in the player's language (English when the language
     * has no file), without regard to case or accents. The answer comes when the prepared text is ready, which is built
     * away from the world threads the first time and again after a chapter changes; the caller is never held up.
     *
     * <p>The future can complete on the search's own thread or, when the text is ready, at once on the caller's. A
     * continuation that touches the world or a page must go back to the right thread first.
     *
     * @param player the player who searches
     * @param query the words; at least 2 characters after case and accents are folded away, cut at 100
     * @return at most 30 hits, titles first, then in the order of the chapters; or a failure with the code
     *     {@code Guide.QueryTooShort} or {@code Guide.SearchFailed}
     * @since API 2.16.0
     */
    CompletableFuture<Result<List<GuideHit>>> search(PlayerId player, String query);

    /**
     * Adds a bookmark. Only an entry the player can open can be bookmarked, and only 32 listed ones are allowed; the
     * bookmarks of entries that are gone or switched off do not count and stay saved, up to 96 in all (the oldest of
     * those go first).
     *
     * @param player the player
     * @param entryId the entry's id
     * @return success, or a failure with the code {@code Guide.NotFound}, {@code Guide.Locked} or
     *     {@code Guide.TooManyBookmarks}
     */
    Result<Void> bookmark(PlayerId player, String entryId);

    /**
     * Removes a bookmark.
     *
     * @param player the player
     * @param entryId the entry's id
     * @return success, or a failure with the code {@code Guide.NotBookmarked}
     */
    Result<Void> unbookmark(PlayerId player, String entryId);

    /**
     * A player's bookmarks, oldest first, for the entries that are registered now. A bookmark of an entry that is gone
     * stays saved and comes back with it.
     *
     * @param player the player
     * @return a copy of the entry ids
     */
    List<String> bookmarks(PlayerId player);

    /**
     * The entry a player opened last, if it is registered now.
     *
     * @param player the player
     * @return the entry id
     */
    Optional<String> lastRead(PlayerId player);

    /**
     * Opens the Guide on one entry for a player who is online: the entry is stored as the one read last, then the
     * Guide tab opens on it. An entry the player cannot open yet is shown as {@code ???}, never as its text, and is not
     * stored. Opening is for oneself; through {@link #actingFor(PlayerId)} another player is refused.
     *
     * @param player the player
     * @param entryId the entry's id
     * @return success, or a failure with the code {@code Guide.NotFound} for an entry that is not registered,
     *     {@code Guide.Empty} when no mod has added a guide, or the reason the panel could not open
     */
    Result<Void> open(PlayerId player, String entryId);
}
