package net.ofatech.controlcore.domain.model.hub;

import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;

public record MenuEntry(String id, Text name, String icon, int order, int count) {

    private static final int MOST_SHOWN = 99;

    public MenuEntry {
        Guard.notBlank(id, "id");
        Guard.notNull(name, "name");
        Guard.notNull(icon, "icon");
    }

    /** What waits on this page, short enough for the menu; empty if nothing does. */
    public String badge() {
        if (count <= 0) {
            return "";
        }
        return count > MOST_SHOWN ? MOST_SHOWN + "+" : Integer.toString(count);
    }
}
