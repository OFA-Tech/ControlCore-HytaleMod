package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * Tables that several mods add to, with one rule for two mods adding the same id. Admins see every clash on the Health
 * tab. Get it from {@link ControlCoreApi#clashes()}.
 *
 * @since API 2.7.0
 */
public interface ClashesApi {

    /**
     * The same API with one player's rights: only admins see the list.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    ClashesApi actingFor(PlayerId player);

    /**
     * Opens a table, making it the first time. The same id always gives the same table, so everyone must use the same
     * entry type for it.
     *
     * @param id the table's id with your mod's id in front, for example {@code helixcore:races}; upper and lower case are the
     *     same
     * @param name its name for admins; the first one given is kept
     * @param <T> what an entry is
     * @return the table
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the id is not {@code modId:key}
     */
    <T> AddonTable<T> table(String id, Text name);

    /**
     * Every entry that more than one mod added.
     *
     * @return the clashes, sorted by table and entry; empty if this API may not see them
     */
    List<Clash> list();
}
