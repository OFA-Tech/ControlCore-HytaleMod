package net.ofatech.controlcore.domain.model.guide;

import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * One page of a chapter.
 *
 * @param id the id, {@code modId:key}, at most 64 characters, kept in lower case
 * @param title the title
 * @param group the heading it is listed under in its chapter, if any
 * @param hint what a player who has not unlocked it reads in its place, if anything
 * @param unlockKey the key that opens it, if it can be locked; an entry without a key is always open
 * @param parts what the page says; at most 40
 * @since API 2.16.0
 */
public record GuideEntry(
        String id,
        Text title,
        Optional<Text> group,
        Optional<Text> hint,
        Optional<String> unlockKey,
        List<GuidePart> parts) {

    /** Checks the values. */
    public GuideEntry {
        id = GuideIds.of(id, "entry id");
        Guard.notNull(title, "title");
        Guard.notNull(group, "group");
        Guard.notNull(hint, "hint");
        unlockKey = Guard.notNull(unlockKey, "unlockKey").map(key -> GuideIds.of(key, "unlock key"));
        parts = List.copyOf(Guard.notNull(parts, "parts"));
    }

    /**
     * An entry that is always open.
     *
     * @param id the id, {@code modId:key}
     * @param title the title
     * @param parts what the page says
     * @return the entry
     */
    public static GuideEntry of(String id, Text title, List<GuidePart> parts) {
        return new GuideEntry(id, title, Optional.empty(), Optional.empty(), Optional.empty(), parts);
    }

    /**
     * The same entry, locked until the player has the key.
     *
     * @param key the unlock key, {@code modId:key}
     * @return the entry
     */
    public GuideEntry lockedBy(String key) {
        return new GuideEntry(id, title, group, hint, Optional.of(key), parts);
    }

    /**
     * The same entry, listed under a heading in its chapter.
     *
     * @param heading the heading
     * @return the entry
     */
    public GuideEntry inGroup(Text heading) {
        return new GuideEntry(id, title, Optional.of(heading), hint, unlockKey, parts);
    }

    /**
     * The same entry, with a hint a player reads while it is locked. Never searched while it is locked.
     *
     * @param text the hint
     * @return the entry
     */
    public GuideEntry withHint(Text text) {
        return new GuideEntry(id, title, group, Optional.of(text), unlockKey, parts);
    }

    /**
     * The mod the entry belongs to.
     *
     * @return the part of the id before the colon
     */
    public String mod() {
        return GuideIds.mod(id);
    }
}
