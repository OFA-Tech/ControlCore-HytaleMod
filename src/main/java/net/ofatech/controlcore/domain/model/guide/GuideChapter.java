package net.ofatech.controlcore.domain.model.guide;

import java.util.List;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A chapter of the Guide: a title, a short introduction and its entries.
 *
 * @param id the id, {@code modId:key}, at most 64 characters, kept in lower case
 * @param title the title
 * @param intro a short introduction; empty text for none
 * @param icon the path of an icon in the mod's assets; empty for none
 * @param order where it is listed among the chapters; lower first, then by id
 * @param entries its entries
 * @since API 2.16.0
 */
public record GuideChapter(String id, Text title, Text intro, String icon, int order, List<GuideEntry> entries) {

    /** Checks the values. */
    public GuideChapter {
        id = GuideIds.of(id, "chapter id");
        Guard.notNull(title, "title");
        Guard.notNull(intro, "intro");
        Guard.notNull(icon, "icon");
        entries = List.copyOf(Guard.notNull(entries, "entries"));
    }

    /**
     * A chapter with no introduction and no icon.
     *
     * @param id the id, {@code modId:key}
     * @param title the title
     * @param entries its entries
     * @return the chapter
     */
    public static GuideChapter of(String id, Text title, List<GuideEntry> entries) {
        return new GuideChapter(id, title, Text.of(""), "", 0, entries);
    }

    /**
     * The same chapter with an introduction.
     *
     * @param text the introduction
     * @return the chapter
     */
    public GuideChapter withIntro(Text text) {
        return new GuideChapter(id, title, text, icon, order, entries);
    }

    /**
     * The same chapter with an icon.
     *
     * @param path the icon's path in the mod's assets
     * @return the chapter
     */
    public GuideChapter withIcon(String path) {
        return new GuideChapter(id, title, intro, path, order, entries);
    }

    /**
     * The same chapter in another place in the list.
     *
     * @param place lower comes first
     * @return the chapter
     */
    public GuideChapter withOrder(int place) {
        return new GuideChapter(id, title, intro, icon, place, entries);
    }

    /**
     * The mod the chapter belongs to.
     *
     * @return the part of the id before the colon
     */
    public String mod() {
        return GuideIds.mod(id);
    }
}
