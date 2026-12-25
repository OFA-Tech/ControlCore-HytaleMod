package net.ofatech.controlcore.api;

import java.util.List;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.result.Result;

/**
 * What mods change on hub pages that are not their own. Get it from {@link HubApi#extensions()}.
 *
 * <p>Admins can turn every extension off with the server setting
 * {@code controlcore:hub-extension.<mod>.<key>.enabled}. {@link #setEnabled} changes it with full rights, like the
 * console.
 *
 * @since API 2.8.0
 */
public interface HubExtensionsApi {

    /**
     * The same API with one player's rights: {@link #register}, {@link #unregister} and {@link #setEnabled} are for
     * admins. A refused {@code setEnabled} fails with {@code Hub.Forbidden}, a refused {@code unregister} does nothing
     * and a refused {@code register} gives a {@link Subscription} that does nothing. Changes are in History under the
     * acting player. Rights are checked at each call.
     *
     * @param player the player to act for
     * @return the API limited to that player's rights
     * @since API 2.14.0
     */
    HubExtensionsApi actingFor(PlayerId player);

    /**
     * Adds an extension. The page may be added later. The same mod adding the same id again replaces its extension. When
     * two mods replace the same element, the higher priority wins, then the mod id that comes first in the alphabet, and
     * admins see the clash on the Health tab.
     *
     * @param modId the mod that adds it
     * @param priority the higher one comes first and wins; use 0 unless it matters
     * @param extension the extension
     * @return close it to take the extension out again
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id is blank, the extension is {@code null},
     *     or it hides or replaces elements of one of ControlCore's own pages ({@code Hub.FixedPage})
     */
    Subscription register(String modId, int priority, HubExtension extension);

    /**
     * Takes a mod's extension out again. Does nothing if that mod has no such extension.
     *
     * @param modId the mod that added it
     * @param extensionId the extension's id
     */
    void unregister(String modId, String extensionId);

    /**
     * Every extension, the ones that admins turned off included.
     *
     * @return the extensions, sorted by page and then in the order they are used
     */
    List<HubExtension> all();

    /**
     * The extensions of one page, the ones that admins turned off included.
     *
     * @param pageId the page's id
     * @return the extensions in the order they are used
     */
    List<HubExtension> of(String pageId);

    /**
     * Whether an extension is used.
     *
     * @param extensionId the extension's id
     * @return {@code false} if an admin turned it off or there is no such extension
     */
    boolean isEnabled(String extensionId);

    /**
     * Turns an extension on or off for everyone.
     *
     * @param extensionId the extension's id
     * @param enabled {@code false} to turn it off
     * @return success, or {@code Hub.UnknownExtension}
     */
    Result<Void> setEnabled(String extensionId, boolean enabled);
}
