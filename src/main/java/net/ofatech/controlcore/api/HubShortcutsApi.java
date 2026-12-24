package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The command buttons that admins have on Home. Get it from {@link HubApi#shortcuts()}. Every change is in History and
 * publishes {@link net.ofatech.controlcore.domain.event.ShortcutsChanged}.
 *
 * @since API 2.8.0
 */
public interface HubShortcutsApi {

    /**
     * The same API with one player's rights: only admins see, change or run anything.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     */
    HubShortcutsApi actingFor(PlayerId player);

    /**
     * All shortcuts.
     *
     * @return the shortcuts in the order Home shows them
     */
    List<Shortcut> list();

    /**
     * Adds a shortcut after the others.
     *
     * @param shortcut the shortcut
     * @return success, or an error such as {@code Hub.ShortcutExists}
     */
    Result<Void> add(Shortcut shortcut);

    /**
     * Changes a shortcut in its place. The new one may have another name.
     *
     * @param name the shortcut's name now; case does not matter
     * @param shortcut what it becomes
     * @return success, or an error such as {@code Hub.UnknownShortcut} or {@code Hub.ShortcutExists}
     */
    Result<Void> edit(String name, Shortcut shortcut);

    /**
     * Removes a shortcut.
     *
     * @param name the shortcut's name; case does not matter
     * @return success, or an error such as {@code Hub.UnknownShortcut}
     */
    Result<Void> remove(String name);

    /**
     * Runs a shortcut's command as a player, with that player's own rights and never as the server. It does not ask for
     * a second press.
     *
     * @param player the online admin who runs it
     * @param name the shortcut's name; case does not matter
     * @return success once the command was handed to the server, or an error such as {@code Hub.ShortcutsForbidden}
     */
    Result<Void> run(PlayerId player, String name);
}
