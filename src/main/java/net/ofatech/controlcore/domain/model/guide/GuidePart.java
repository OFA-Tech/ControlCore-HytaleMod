package net.ofatech.controlcore.domain.model.guide;

import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * One piece of an entry: a heading, a paragraph or a fact (a label and a value).
 *
 * @param kind what it is
 * @param text the heading, the paragraph or the label of the fact
 * @param value the value of a fact; empty for the other kinds
 * @param unlockKey the key that must be unlocked for the player to see this part, if any
 * @since API 2.16.0
 */
public record GuidePart(Kind kind, Text text, Text value, Optional<String> unlockKey) {

    /** What a part is. */
    public enum Kind {
        HEADING,
        PARAGRAPH,
        FACT
    }

    /** Checks the values. */
    public GuidePart {
        Guard.notNull(kind, "kind");
        Guard.notNull(text, "text");
        Guard.notNull(value, "value");
        unlockKey = Guard.notNull(unlockKey, "unlockKey").map(key -> GuideIds.of(key, "unlock key"));
    }

    /**
     * A heading.
     *
     * @param text the heading
     * @return the part
     */
    public static GuidePart heading(Text text) {
        return new GuidePart(Kind.HEADING, text, Text.of(""), Optional.empty());
    }

    /**
     * A paragraph.
     *
     * @param text the paragraph
     * @return the part
     */
    public static GuidePart paragraph(Text text) {
        return new GuidePart(Kind.PARAGRAPH, text, Text.of(""), Optional.empty());
    }

    /**
     * A fact, shown as a label and a value.
     *
     * @param label the label, for example "Health"
     * @param value the value, for example "40"
     * @return the part
     */
    public static GuidePart fact(Text label, Text value) {
        return new GuidePart(Kind.FACT, label, value, Optional.empty());
    }

    /**
     * The same part, shown only to a player who has the key.
     *
     * @param key the unlock key, {@code modId:key}, at most 64 characters
     * @return the part
     */
    public GuidePart lockedBy(String key) {
        return new GuidePart(kind, text, value, Optional.of(key));
    }
}
