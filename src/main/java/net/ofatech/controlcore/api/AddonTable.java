package net.ofatech.controlcore.api;

import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;

/**
 * Entries that several mods can add to, with one winner per id whatever the loading order: the higher priority, then the
 * mod id that comes first in the alphabet. Upper and lower case are the same in every id, and ids are given back in lower
 * case. Get it from {@link ClashesApi#table}. Safe to use from any thread.
 *
 * @param <T> what an entry is
 * @since API 2.7.0
 */
public interface AddonTable<T> {

    /**
     * Adds an entry. The same mod adding the same id again replaces its own entry.
     *
     * @param modId the mod that adds it
     * @param entryId the entry's id, for example {@code vampires:lord}
     * @param priority the higher one wins; use 0 unless the entry is meant to replace another mod's
     * @param entry the entry, taken as a whole
     * @return close it to take the entry out again; the next mod in line then takes over
     * @throws net.ofatech.controlcore.domain.guard.DomainException if an id is blank or the entry is {@code null}
     */
    Subscription put(String modId, String entryId, int priority, T entry);

    /**
     * Finds the entry in use.
     *
     * @param entryId the entry's id
     * @return the winner's entry, or empty if no mod added one
     */
    Optional<T> find(String entryId);

    /**
     * Every entry in use.
     *
     * @return a copy with the winners by lower case id, sorted by id
     */
    Map<String, T> all();
}
