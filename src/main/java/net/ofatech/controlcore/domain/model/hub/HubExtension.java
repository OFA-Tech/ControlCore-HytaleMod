package net.ofatech.controlcore.domain.model.hub;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;

/**
 * What a mod changes on a hub page that is not its own. It only shows to players who may see that page.
 *
 * @param id the extension's id with the mod in front, for example {@code wolves:clan-feud}; kept in lower case
 * @param pageId the page, from another mod or ControlCore's own
 * @param add what comes after the page's own elements for a player, asked again on every click
 * @param hide ids of elements to leave out; not for ControlCore's own pages
 * @param replace elements to show instead of others, by the id of the other; not for ControlCore's own pages
 * @param onClick what the buttons and controls of this extension do
 * @since API 2.8.0
 */
public record HubExtension(
        String id,
        String pageId,
        Function<PlayerId, List<HubElement>> add,
        Set<String> hide,
        Map<String, HubElement> replace,
        Function<HubClick, HubReply> onClick) {

    /** Checks the values. */
    public HubExtension {
        id = SettingId.of(id).toString();
        pageId = SettingId.of(pageId).toString();
        Guard.notNull(add, "add");
        hide = Set.copyOf(Guard.notNull(hide, "hide"));
        replace = Map.copyOf(Guard.notNull(replace, "replace"));
        Guard.notNull(onClick, "onClick");
    }

    /**
     * Makes an extension that changes nothing yet.
     *
     * @param id the extension's id, {@code modId:key}
     * @param pageId the page it is for
     * @return the extension
     */
    public static HubExtension of(String id, String pageId) {
        return new HubExtension(id, pageId, player -> List.of(), Set.of(), Map.of(), click -> HubReply.none());
    }

    /**
     * The same extension with elements after the page's own.
     *
     * @param elements what to add for a player
     * @return the new extension
     */
    public HubExtension adding(Function<PlayerId, List<HubElement>> elements) {
        return new HubExtension(id, pageId, elements, hide, replace, onClick);
    }

    /**
     * The same extension, leaving out one more element of the page.
     *
     * @param elementId the element's id; not a card inside a grid
     * @return the new extension
     */
    public HubExtension hiding(String elementId) {
        Set<String> more = new HashSet<>(hide);
        more.add(Guard.notBlank(elementId, "elementId"));
        return new HubExtension(id, pageId, add, more, replace, onClick);
    }

    /**
     * The same extension, showing something else in the place of one more element of the page.
     *
     * @param elementId the element's id; not a card inside a grid
     * @param instead what to show; its clicks come to this extension
     * @return the new extension
     */
    public HubExtension replacing(String elementId, HubElement instead) {
        Map<String, HubElement> more = new HashMap<>(replace);
        more.put(Guard.notBlank(elementId, "elementId"), Guard.notNull(instead, "instead"));
        return new HubExtension(id, pageId, add, hide, more, onClick);
    }

    /**
     * The same extension with something to do when a player clicks.
     *
     * @param action what its buttons and controls do
     * @return the new extension
     */
    public HubExtension onClick(Function<HubClick, HubReply> action) {
        return new HubExtension(id, pageId, add, hide, replace, action);
    }
}
