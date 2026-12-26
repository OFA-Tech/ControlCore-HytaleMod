package net.ofatech.controlcore.domain.model.guide;

/**
 * One result of a Guide search, in the searching player's language.
 *
 * <p>{@code entryId} and {@code chapterId} are for opening and bookmarking; they hold the mod's id, so a page must not
 * show them to a player.
 *
 * @param entryId the entry's id
 * @param chapterId the id of the chapter that holds it
 * @param title the entry's title
 * @param chapterTitle the chapter's title
 * @since API 2.16.0
 */
public record GuideHit(String entryId, String chapterId, String title, String chapterTitle) {}
