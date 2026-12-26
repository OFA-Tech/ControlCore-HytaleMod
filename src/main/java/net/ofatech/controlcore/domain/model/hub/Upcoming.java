package net.ofatech.controlcore.domain.model.hub;

import java.time.Instant;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * Something that will happen at a moment, shown on Home under "Coming up".
 *
 * @param id the id with the mod in front, for example {@code vampires:full-moon}; kept in lower case. The part before
 *     the colon is the mod the limits count for
 * @param title what will happen, in the player's language, for example "Full moon". The player reads "Full moon in
 *     2 h", so leave the time out. Shown cut after 60 characters
 * @param at when it happens
 * @since API 2.15.0
 */
public record Upcoming(String id, Text title, Instant at) {

    /** Checks the values. */
    public Upcoming {
        id = SettingId.of(id).toString();
        Guard.notNull(title, "title");
        Guard.notNull(at, "at");
    }

    /**
     * Makes an entry.
     *
     * @param id the id, {@code modId:key}
     * @param title what will happen
     * @param at when it happens
     * @return the entry
     */
    public static Upcoming of(String id, Text title, Instant at) {
        return new Upcoming(id, title, at);
    }

    /**
     * The mod the entry belongs to, as the part of its id before the colon.
     *
     * @return the mod
     */
    public String mod() {
        return id.substring(0, id.indexOf(':'));
    }
}
