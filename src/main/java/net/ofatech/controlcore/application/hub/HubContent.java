package net.ofatech.controlcore.application.hub;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;

/**
 * What is on a page for one player.
 *
 * @param from the extension that each id came from, for the ids that are not the page's own
 */
record HubContent(List<HubElement> elements, Map<String, HubExtensions.Added> from) {

    HubContent {
        elements = List.copyOf(elements);
        from = Map.copyOf(from);
    }

    Optional<HubExtensions.Added> addedBy(String elementId) {
        return Optional.ofNullable(from.get(elementId));
    }

    /** Every id in these elements, what their cards open included. */
    static Set<String> ids(List<HubElement> elements) {
        Set<String> ids = new HashSet<>();
        usedTwice(elements, ids);
        return ids;
    }

    /**
     * The first id that is already in {@code seen}, after adding the ones before it. Counts what the cards open too: a
     * click only carries the id, so the mod could not tell two of them apart.
     */
    static Optional<String> usedTwice(List<HubElement> elements, Set<String> seen) {
        for (HubElement element : elements) {
            if (!seen.add(element.id())) {
                return Optional.of(element.id());
            }
            if (element instanceof HubElement.CardGrid grid) {
                for (HubElement.Card card : grid.cards()) {
                    if (!seen.add(card.id())) {
                        return Optional.of(card.id());
                    }
                }
                for (List<HubElement> details : grid.details().values()) {
                    Optional<String> inside = usedTwice(details, seen);
                    if (inside.isPresent()) {
                        return inside;
                    }
                }
            }
            for (HubButton button : buttonsOf(element)) {
                if (!seen.add(button.id())) {
                    return Optional.of(button.id());
                }
            }
        }
        return Optional.empty();
    }

    /** The buttons an element shows, without those in a card's details. */
    static List<HubButton> buttonsOf(HubElement element) {
        if (element instanceof HubElement.Buttons row) {
            return row.buttons();
        }
        if (element instanceof HubElement.Card card) {
            return card.button().stream().toList();
        }
        if (element instanceof HubElement.Empty empty) {
            return empty.button().stream().toList();
        }
        if (element instanceof HubElement.CardGrid grid) {
            return grid.cards().stream().flatMap(card -> card.button().stream()).toList();
        }
        return List.of();
    }
}
