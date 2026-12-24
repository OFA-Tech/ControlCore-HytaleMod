package net.ofatech.controlcore.domain.model.hub;

import java.util.List;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * A page that a mod adds to the hub.
 *
 * @param id the page's id with the mod in front, for example {@code vampires:clan}; kept in lower case
 * @param name its name in the menu
 * @param icon the picture's path, such as {@code Pages/Vampires/Clan.png}; empty for none
 * @param order lower comes first
 * @param visibleTo who may see it, asked when it is drawn and again on every click
 * @param content what is on it for a player, asked again on every click
 * @param onClick what its buttons and controls do
 * @since API 2.8.0
 */
public record HubPage(
        String id,
        Text name,
        String icon,
        int order,
        Predicate<PlayerId> visibleTo,
        Function<PlayerId, List<HubElement>> content,
        Function<HubClick, HubReply> onClick) {

    /** Checks the values. */
    public HubPage {
        id = SettingId.of(id).toString();
        Guard.notNull(name, "name");
        Guard.notNull(icon, "icon");
        Guard.notNull(visibleTo, "visibleTo");
        Guard.notNull(content, "content");
        Guard.notNull(onClick, "onClick");
    }

    /**
     * Makes a page that everyone may see and that has no buttons.
     *
     * @param id the page's id, {@code modId:key}
     * @param name its name in the menu
     * @param content what is on it for a player
     * @return the page
     */
    public static HubPage of(String id, Text name, Function<PlayerId, List<HubElement>> content) {
        return new HubPage(id, name, "", 0, player -> true, content, click -> HubReply.none());
    }

    /**
     * The same page with a picture.
     *
     * @param path the picture's path
     * @return the new page
     */
    public HubPage withIcon(String path) {
        return new HubPage(id, name, path, order, visibleTo, content, onClick);
    }

    /**
     * The same page at another place.
     *
     * @param changed lower comes first
     * @return the new page
     */
    public HubPage withOrder(int changed) {
        return new HubPage(id, name, icon, changed, visibleTo, content, onClick);
    }

    /**
     * The same page for some players only.
     *
     * @param who who may see it
     * @return the new page
     */
    public HubPage onlyFor(Predicate<PlayerId> who) {
        return new HubPage(id, name, icon, order, who, content, onClick);
    }

    /**
     * The same page with something to do when a player clicks.
     *
     * @param action what its buttons and controls do
     * @return the new page
     */
    public HubPage onClick(Function<HubClick, HubReply> action) {
        return new HubPage(id, name, icon, order, visibleTo, content, action);
    }
}
