package net.ofatech.controlcore.domain.model.hub;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/** The Mod Hub and the pages of mods, as one player sees them in one opened panel. */
public interface HubView {

    /**
     * What to draw.
     *
     * @param pageId the page; empty if none is open any more
     * @param cardId the card whose details these are; empty for the page itself
     * @param title the name of the page
     * @param notice the answer to the last click; may be empty
     * @param builtIn the built-in page to go to instead
     * @param canGoBack whether {@link HubView#back()} leads somewhere
     * @param places the named place of each element that has one, from the same read as the elements
     */
    record View(
            String pageId,
            String cardId,
            Text title,
            List<HubElement> elements,
            String notice,
            Optional<ControlPanelTab> builtIn,
            boolean canGoBack,
            Map<String, String> places) {

        public View(
                String pageId,
                String cardId,
                Text title,
                List<HubElement> elements,
                String notice,
                Optional<ControlPanelTab> builtIn,
                boolean canGoBack) {
            this(pageId, cardId, title, elements, notice, builtIn, canGoBack, Map.of());
        }

        /** The named place on Home an element belongs to; empty for one without a place. */
        public String placeOf(String elementId) {
            return places.getOrDefault(elementId, "");
        }

        public boolean closed() {
            return pageId.isEmpty();
        }
    }

    /** The id of the page that is open; empty if none is. */
    String pageId();

    /** What is open now, read again. */
    View current();

    /** Whether this control is waiting for a mod's answer. */
    default boolean pending(String elementId) {
        return false;
    }

    /** Keeps what was typed in a field, in memory only, so a redraw does not empty it. */
    default void typed(String drawnPage, String drawnCard, String fieldId, String text) {}

    /** Goes to a page without drawing it, so it is first built on the thread that draws. False if it is not there. */
    default boolean go(String pageId) {
        return !open(pageId).closed();
    }

    /**
     * Opens a mod's page, the Mod Hub itself, or what mods add to a built-in page. Closed if the player may not see it.
     */
    View open(String pageId);

    View back();

    /** Whether mods add something to this built-in page, or to this player's profile, for the player who looks. */
    boolean hasExtras(String pageId);

    /**
     * A click on something that was drawn on a page, or on a card's details.
     *
     * @return what to draw; empty if the player is somewhere else by now, as after a double click
     */
    Optional<View> click(String drawnPage, String drawnCard, String elementId, Optional<String> value);

    /** How many things wait for this player's answer. */
    int waiting();

    /** The time each waiting item on Home has left, by the id of its card; empty on any other page. */
    Map<String, Text> timesLeft();

    /** Whether the server shows player heads. Their pictures come from a website that gets the player's name. */
    boolean showsHeads();

    /** The player's picture, sent to the viewer; empty when the initial is to be shown. */
    CompletionStage<Optional<Avatar>> picture(PlayerId of, AvatarRequest.Shot shot);

    /** Whether this player keeps the setting on Home. */
    boolean isFavourite(SettingId setting);

    /**
     * Puts a setting on this player's Home, or takes it off.
     *
     * @return why it could not be done; empty if it was
     */
    String toggleFavourite(SettingId setting);

    /** The pages an admin pinned to the menu and this player may see. */
    List<MenuEntry> pinned();
}
