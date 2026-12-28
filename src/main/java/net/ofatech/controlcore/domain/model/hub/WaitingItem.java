package net.ofatech.controlcore.domain.model.hub;

import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;

/**
 * Something that waits for a player's answer, such as an invitation.
 *
 * @param id the item's id with the mod in front, for example {@code vampires:invite}; kept in lower case
 * @param modId the full id of the mod that handles the answer, for example {@code Someone:Vampires}
 * @param title the first line
 * @param body what it is about; empty text shows nothing
 * @param answers what the player can choose, in this order: the text of each button by the answer's id. Without any, the
 *     item stays until it runs out or the mod withdraws it
 * @param until when it runs out; empty never does
 * @param from the player who caused it, such as the one who sent an invitation; empty if nobody did
 * @param since when the wait began, for a bar of the time left; empty shows the time as text only. Since API 2.27.0
 * @since API 2.8.0
 */
public record WaitingItem(
        String id,
        String modId,
        Text title,
        Text body,
        Map<String, Text> answers,
        Optional<Instant> until,
        Optional<PlayerInfo> from,
        Optional<Instant> since) {

    /** Checks the values. */
    public WaitingItem {
        id = SettingId.of(id).toString();
        modId = Guard.notBlank(modId, "modId").strip();
        if (!modId.matches("[^:]+:[^:]+")) {
            throw new DomainException("modId must be the mod's full id, such as Someone:Vampires, not " + modId);
        }
        Guard.notNull(title, "title");
        Guard.notNull(body, "body");
        Guard.notNull(answers, "answers").forEach((answer, label) -> {
            Guard.notBlank(answer, "answer");
            Guard.notNull(label, "label");
        });
        answers = Collections.unmodifiableMap(new LinkedHashMap<>(answers));
        Guard.notNull(until, "until");
        Guard.notNull(from, "from");
        Guard.notNull(since, "since");
    }

    /**
     * An item without a start time, as before API 2.27.0.
     *
     * @param id the item's id
     * @param modId the mod's full id
     * @param title the first line
     * @param body what it is about
     * @param answers what the player can choose
     * @param until when it runs out
     * @param from the player who caused it
     */
    public WaitingItem(
            String id,
            String modId,
            Text title,
            Text body,
            Map<String, Text> answers,
            Optional<Instant> until,
            Optional<PlayerInfo> from) {
        this(id, modId, title, body, answers, until, from, Optional.empty());
    }

    /**
     * Makes an item without answers that never runs out.
     *
     * @param id the item's id, {@code modId:key}
     * @param modId the full id of the mod that handles the answer
     * @param title the first line
     * @param body what it is about
     * @return the item
     */
    public static WaitingItem of(String id, String modId, Text title, Text body) {
        return new WaitingItem(id, modId, title, body, Map.of(), Optional.empty(), Optional.empty(), Optional.empty());
    }

    /**
     * The same item with one more answer, after the others.
     *
     * @param answer the answer's id, which the mod gets back
     * @param label the text of its button
     * @return the new item
     */
    public WaitingItem withAnswer(String answer, Text label) {
        Map<String, Text> more = new LinkedHashMap<>(answers);
        more.put(Guard.notBlank(answer, "answer"), Guard.notNull(label, "label"));
        return new WaitingItem(id, modId, title, body, more, until, from, since);
    }

    /**
     * The same item, running out at a moment.
     *
     * @param end when it runs out
     * @return the new item
     */
    public WaitingItem until(Instant end) {
        return new WaitingItem(id, modId, title, body, answers, Optional.of(end), from, since);
    }

    /**
     * The same item, coming from a player. The hub shows their name and, if the server shows player heads, their head.
     *
     * @param player who caused it
     * @return the new item
     */
    public WaitingItem from(PlayerInfo player) {
        return new WaitingItem(id, modId, title, body, answers, until, Optional.of(player), since);
    }

    /**
     * The same item, waiting since a moment. With {@link #until(Instant)} the hub can show how much of the time is left.
     *
     * @param start when the wait began
     * @return the new item
     * @since API 2.27.0
     */
    public WaitingItem since(Instant start) {
        return new WaitingItem(id, modId, title, body, answers, until, from, Optional.of(start));
    }
}
