package net.ofatech.controlcore.domain.model.hub;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * One piece of a hub page. A mod says what is on the page and ControlCore draws it, in the look each player chose. Make
 * elements with their {@code of} methods, which keep working when a later version adds a field.
 *
 * @since API 2.8.0
 */
public sealed interface HubElement {

    /**
     * The element's id. It is used once per page, and tells the page's code what was clicked.
     *
     * @return the id
     */
    String id();

    /** How far along the thing on a card is. */
    enum Mark {
        /** Nothing to say. */
        PLAIN(Text.of("")),
        /** In use or going on now. */
        LIVE(Text.key("controlcore.hub.mark.live", "Active")),
        /** Finished or owned. */
        DONE(Text.key("controlcore.hub.mark.done", "Done")),
        /** Not available yet. */
        LOCKED(Text.key("controlcore.hub.mark.locked", "Locked"));

        private final Text words;

        Mark(Text words) {
            this.words = words;
        }

        /**
         * The mark in words, in the player's language.
         *
         * @return the words; empty text for {@link #PLAIN}
         */
        public Text words() {
            return words;
        }
    }

    /**
     * A card's colour, if the mod wants one. It is decoration only: whatever it stands for is also said by the card's
     * {@link Card#state() state} or its text.
     */
    enum Accent {
        /** The normal card. */
        NONE,
        /** Red. */
        RED,
        /** Gold. */
        GOLD,
        /** Green. */
        GREEN,
        /** Blue. */
        BLUE,
        /** Violet. */
        VIOLET
    }

    /**
     * A heading.
     *
     * @param id the element's id
     * @param text the heading
     */
    record Heading(String id, Text text) implements HubElement {

        /** Checks the values. */
        public Heading {
            Guard.notBlank(id, "id");
            Guard.notNull(text, "text");
        }

        /**
         * Makes a heading.
         *
         * @param id the element's id
         * @param text the heading
         * @return the element
         */
        public static Heading of(String id, Text text) {
            return new Heading(id, text);
        }
    }

    /**
     * Running text.
     *
     * @param id the element's id
     * @param text the text
     */
    record Paragraph(String id, Text text) implements HubElement {

        /** Checks the values. */
        public Paragraph {
            Guard.notBlank(id, "id");
            Guard.notNull(text, "text");
        }

        /**
         * Makes a paragraph.
         *
         * @param id the element's id
         * @param text the text
         * @return the element
         */
        public static Paragraph of(String id, Text text) {
            return new Paragraph(id, text);
        }
    }

    /**
     * A name with its value, such as "Clan: Night".
     *
     * @param id the element's id
     * @param label the name
     * @param value the value
     */
    record Fact(String id, Text label, Text value) implements HubElement {

        /** Checks the values. */
        public Fact {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
            Guard.notNull(value, "value");
        }

        /**
         * Makes a fact.
         *
         * @param id the element's id
         * @param label the name
         * @param value the value
         * @return the element
         */
        public static Fact of(String id, Text label, Text value) {
            return new Fact(id, label, value);
        }
    }

    /**
     * A progress bar.
     *
     * @param id the element's id
     * @param label what it measures
     * @param value how much there is
     * @param max how much is full; 0 draws an empty bar
     */
    record Progress(String id, Text label, double value, double max) implements HubElement {

        /** Checks the values. */
        public Progress {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
            requireNumbers(id, value, max);
        }

        /**
         * Makes a progress bar.
         *
         * @param id the element's id
         * @param label what it measures
         * @param value how much there is
         * @param max how much is full
         * @return the element
         */
        public static Progress of(String id, Text label, double value, double max) {
            return new Progress(id, label, value, max);
        }

        /**
         * How full the bar is.
         *
         * @return from 0 to 1
         */
        public double fraction() {
            return max <= 0 ? 0 : Math.clamp(value / max, 0.0, 1.0);
        }
    }

    /**
     * A card.
     *
     * @param id the element's id
     * @param title the title
     * @param corner a short text in the corner, such as a level; may be empty text
     * @param body the text under the title
     * @param mark how far along it is
     * @param state the mark in words, always shown with it; empty text only for {@link Mark#PLAIN}
     * @param accent the colour, decoration only
     * @param button the card's button
     */
    record Card(
            String id,
            Text title,
            Text corner,
            Text body,
            Mark mark,
            Text state,
            Accent accent,
            Optional<HubButton> button)
            implements HubElement {

        /** Checks the values. */
        public Card {
            Guard.notBlank(id, "id");
            Guard.notNull(title, "title");
            Guard.notNull(corner, "corner");
            Guard.notNull(body, "body");
            Guard.notNull(mark, "mark");
            Guard.notNull(state, "state");
            Guard.notNull(accent, "accent");
            Guard.notNull(button, "button");
            if (mark != Mark.PLAIN && state.fallbackText().isBlank()) {
                throw new DomainException("Card " + id + " must say its mark " + mark + " in words");
            }
        }

        /**
         * Makes a normal card without a button.
         *
         * @param id the element's id
         * @param title the title
         * @param body the text under the title
         * @return the element
         */
        public static Card of(String id, Text title, Text body) {
            return new Card(
                    id, title, Text.of(""), body, Mark.PLAIN, Mark.PLAIN.words(), Accent.NONE, Optional.empty());
        }

        /**
         * The same card with a short text in the corner.
         *
         * @param text the text
         * @return the new card
         */
        public Card withCorner(Text text) {
            return new Card(id, title, text, body, mark, state, accent, button);
        }

        /**
         * The same card with a mark, said in ControlCore's words.
         *
         * @param changed the mark
         * @return the new card
         */
        public Card withMark(Mark changed) {
            return withMark(changed, changed.words());
        }

        /**
         * The same card with a mark, said in the mod's own words.
         *
         * @param changed the mark
         * @param words what it means here, for example "Needs level 5"
         * @return the new card
         */
        public Card withMark(Mark changed, Text words) {
            return new Card(id, title, corner, body, changed, words, accent, button);
        }

        /**
         * The same card in a colour.
         *
         * @param changed the colour
         * @return the new card
         */
        public Card withAccent(Accent changed) {
            return new Card(id, title, corner, body, mark, state, changed, button);
        }

        /**
         * The same card with a button.
         *
         * @param added the button
         * @return the new card
         */
        public Card withButton(HubButton added) {
            return new Card(id, title, corner, body, mark, state, accent, Optional.of(added));
        }
    }

    /**
     * Cards side by side. A card with details opens them when it is clicked.
     *
     * @param id the element's id
     * @param cards the cards
     * @param total how many there are to find, shown as "x / y found"; empty shows no count
     * @param details what a card opens, by the card's id
     */
    record CardGrid(String id, List<Card> cards, OptionalInt total, Map<String, List<HubElement>> details)
            implements HubElement {

        /** Checks and copies the values. */
        public CardGrid {
            Guard.notBlank(id, "id");
            cards = List.copyOf(Guard.notNull(cards, "cards"));
            Guard.notNull(total, "total");
            Map<String, List<HubElement>> copy = new LinkedHashMap<>();
            Guard.notNull(details, "details").forEach((card, elements) -> copy.put(card, List.copyOf(elements)));
            details = Collections.unmodifiableMap(copy);
        }

        /**
         * Makes a grid without a count or details.
         *
         * @param id the element's id
         * @param cards the cards
         * @return the element
         */
        public static CardGrid of(String id, List<Card> cards) {
            return new CardGrid(id, cards, OptionalInt.empty(), Map.of());
        }

        /**
         * The same grid with a "x / y found" count.
         *
         * @param all how many there are to find
         * @return the new grid
         */
        public CardGrid withTotal(int all) {
            return new CardGrid(id, cards, OptionalInt.of(all), details);
        }

        /**
         * The same grid with what its cards open.
         *
         * @param byCard the elements by the card's id
         * @return the new grid
         */
        public CardGrid withDetails(Map<String, List<HubElement>> byCard) {
            return new CardGrid(id, cards, total, byCard);
        }
    }

    /**
     * A player with a line of text, and their head if the server shows player heads.
     *
     * @param id the element's id
     * @param player the player
     * @param text the line, which should have the player's name in it
     */
    record Person(String id, PlayerInfo player, Text text) implements HubElement {

        /** Checks the values. */
        public Person {
            Guard.notBlank(id, "id");
            Guard.notNull(player, "player");
            Guard.notNull(text, "text");
        }

        /**
         * Makes a line about a player.
         *
         * @param id the element's id
         * @param player the player
         * @param text the line, which should have the player's name in it
         * @return the element
         */
        public static Person of(String id, PlayerInfo player, Text text) {
            return new Person(id, player, text);
        }
    }

    /**
     * A list of lines.
     *
     * @param id the element's id
     * @param lines the lines
     */
    record Items(String id, List<Text> lines) implements HubElement {

        /** Checks and copies the values. */
        public Items {
            Guard.notBlank(id, "id");
            lines = List.copyOf(Guard.notNull(lines, "lines"));
        }

        /**
         * Makes a list.
         *
         * @param id the element's id
         * @param lines the lines
         * @return the element
         */
        public static Items of(String id, List<Text> lines) {
            return new Items(id, lines);
        }
    }

    /**
     * Buttons in a row.
     *
     * @param id the element's id
     * @param buttons the buttons
     */
    record Buttons(String id, List<HubButton> buttons) implements HubElement {

        /** Checks and copies the values. */
        public Buttons {
            Guard.notBlank(id, "id");
            buttons = List.copyOf(Guard.notNull(buttons, "buttons"));
        }

        /**
         * Makes a row of buttons.
         *
         * @param id the element's id
         * @param buttons the buttons
         * @return the element
         */
        public static Buttons of(String id, HubButton... buttons) {
            return new Buttons(id, List.of(buttons));
        }
    }

    /**
     * A switch.
     *
     * @param id the element's id
     * @param label what it switches
     * @param on whether it is on
     */
    record Toggle(String id, Text label, boolean on) implements HubElement {

        /** Checks the values. */
        public Toggle {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
        }

        /**
         * Makes a switch.
         *
         * @param id the element's id
         * @param label what it switches
         * @param on whether it is on
         * @return the element
         */
        public static Toggle of(String id, Text label, boolean on) {
            return new Toggle(id, label, on);
        }
    }

    /**
     * A slider.
     *
     * @param id the element's id
     * @param label what it sets
     * @param value where it stands
     * @param min the lowest value
     * @param max the highest value
     * @param step how far one step goes, more than 0
     */
    record Slider(String id, Text label, double value, double min, double max, double step) implements HubElement {

        /** Checks the values. */
        public Slider {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
            requireNumbers(id, value, min, max, step);
            if (min > max) {
                throw new DomainException("Slider " + id + " has a min of " + min + " over its max of " + max);
            }
            if (step <= 0) {
                throw new DomainException("Slider " + id + " needs a step above 0");
            }
        }

        /**
         * Makes a slider.
         *
         * @param id the element's id
         * @param label what it sets
         * @param value where it stands
         * @param min the lowest value
         * @param max the highest value
         * @param step how far one step goes
         * @return the element
         */
        public static Slider of(String id, Text label, double value, double min, double max, double step) {
            return new Slider(id, label, value, min, max, step);
        }
    }

    /**
     * A list to choose one value from.
     *
     * @param id the element's id
     * @param label what it sets
     * @param value the chosen value
     * @param options the names by value, in the order they are shown
     */
    record Dropdown(String id, Text label, String value, Map<String, Text> options) implements HubElement {

        /** Checks and copies the values. */
        public Dropdown {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
            Guard.notNull(value, "value");
            options = Collections.unmodifiableMap(new LinkedHashMap<>(Guard.notNull(options, "options")));
        }

        /**
         * Makes a dropdown.
         *
         * @param id the element's id
         * @param label what it sets
         * @param value the chosen value
         * @param options the names by value; use a {@link LinkedHashMap} to keep their order
         * @return the element
         */
        public static Dropdown of(String id, Text label, String value, Map<String, Text> options) {
            return new Dropdown(id, label, value, options);
        }
    }

    /**
     * A text field.
     *
     * @param id the element's id
     * @param label what it sets
     * @param value the text in it
     * @param maxLength the most characters it takes, 1 or more
     * @param submitLabel the label for the field's submit button; empty uses the standard Save label
     */
    record Field(String id, Text label, String value, int maxLength, Optional<Text> submitLabel) implements HubElement {

        /** Checks the values. */
        public Field {
            Guard.notBlank(id, "id");
            Guard.notNull(label, "label");
            Guard.notNull(value, "value");
            Guard.notNull(submitLabel, "submitLabel");
            if (maxLength < 1) {
                throw new DomainException("Field " + id + " needs a length of 1 or more");
            }
        }

        public Field(String id, Text label, String value, int maxLength) {
            this(id, label, value, maxLength, Optional.empty());
        }

        /**
         * Makes a text field.
         *
         * @param id the element's id
         * @param label what it sets
         * @param value the text in it
         * @param maxLength the most characters it takes
         * @return the element
         */
        public static Field of(String id, Text label, String value, int maxLength) {
            return new Field(id, label, value, maxLength);
        }
    }

    /**
     * The row of a setting that is already registered, with its real control. The player's rights on the setting apply.
     *
     * @param id the element's id
     * @param settingId the setting, for example {@code homes:max-homes}
     */
    record SettingRow(String id, String settingId) implements HubElement {

        /** Checks the values. */
        public SettingRow {
            Guard.notBlank(id, "id");
            settingId = SettingId.of(settingId).toString();
        }

        /**
         * Makes a setting's row.
         *
         * @param id the element's id
         * @param settingId the setting
         * @return the element
         */
        public static SettingRow of(String id, String settingId) {
            return new SettingRow(id, settingId);
        }
    }

    /**
     * What to show when there is nothing yet.
     *
     * @param id the element's id
     * @param text why it is empty, or what to do
     * @param button a button that helps
     */
    record Empty(String id, Text text, Optional<HubButton> button) implements HubElement {

        /** Checks the values. */
        public Empty {
            Guard.notBlank(id, "id");
            Guard.notNull(text, "text");
            Guard.notNull(button, "button");
        }

        /**
         * Makes an empty state without a button.
         *
         * @param id the element's id
         * @param text why it is empty, or what to do
         * @return the element
         */
        public static Empty of(String id, Text text) {
            return new Empty(id, text, Optional.empty());
        }

        /**
         * The same empty state with a button.
         *
         * @param added the button
         * @return the new element
         */
        public Empty withButton(HubButton added) {
            return new Empty(id, text, Optional.of(added));
        }
    }

    private static void requireNumbers(String id, double... values) {
        for (double value : values) {
            if (!Double.isFinite(value)) {
                throw new DomainException("Element " + id + " has a value that is not a number: " + value);
            }
        }
    }
}
