package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;
import net.ofatech.controlcore.application.hub.HubPages.Added;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Result;

/** One player on the pages that mods add. Every click reads the page and the player's right to it again. */
public final class HubSession {

    private static final long CONFIRM_MILLIS = 10_000;

    /**
     * What to draw.
     *
     * @param pageId the page; empty if none is open any more
     * @param cardId the card whose details these are; empty for the page itself
     * @param notice the answer to the last click; may be empty
     * @param builtIn the built-in page to go to instead
     */
    public record View(
            String pageId, String cardId, List<HubElement> elements, String notice, Optional<ControlPanelTab> builtIn) {

        public boolean canGoBack() {
            return !cardId.isEmpty();
        }

        public boolean closed() {
            return pageId.isEmpty();
        }
    }

    private final PlayerId player;
    private final HubPages pages;
    private final Predicate<ControlPanelTab> mayOpen;
    private final Translator tr;
    private final EventPublisher publisher;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);
    private final List<String> openCards = new ArrayList<>();
    private String pageId = "";

    public HubSession(
            PlayerId player,
            HubPages pages,
            Predicate<ControlPanelTab> mayOpen,
            Translator tr,
            EventPublisher publisher) {
        this.player = player;
        this.pages = pages;
        this.mayOpen = mayOpen;
        this.tr = tr;
        this.publisher = publisher;
    }

    public View open(String id) {
        show(id);
        return view("");
    }

    public View back() {
        confirm.disarm();
        if (!openCards.isEmpty()) {
            openCards.removeLast();
        }
        return view("");
    }

    /**
     * A click on something that was drawn on a page, or on a card's details.
     *
     * @return what to draw; empty if the player is somewhere else by now, as after a double click
     */
    public Optional<View> click(String drawnPage, String drawnCard, String elementId, Optional<String> value) {
        return drawnPage.equals(pageId) && drawnCard.equals(openCard())
                ? Optional.of(click(elementId, value))
                : Optional.empty();
    }

    private String openCard() {
        return openCards.isEmpty() ? "" : openCards.getLast();
    }

    private View click(String elementId, Optional<String> value) {
        Optional<Added> page = pages.find(player, pageId);
        if (page.isEmpty()) {
            return close(gone());
        }
        Result<List<HubElement>> content = pages.read(player, page.get());
        if (content.isFailure()) {
            return view("");
        }
        for (HubElement element : shown(content.value())) {
            if (element.id().equals(elementId) && isControl(element)) {
                confirm.disarm();
                return value.filter(text -> takes(element, text)).isPresent()
                        ? run(page.get(), elementId, value)
                        : view(tr.t("controlcore.hub.value_refused"));
            }
            if (element instanceof HubElement.CardGrid grid && grid.details().containsKey(elementId)) {
                confirm.disarm();
                openCards.add(elementId);
                return view("");
            }
            for (HubButton button : HubPages.buttonsOf(element)) {
                if (button.id().equals(elementId)) {
                    return press(page.get(), button);
                }
            }
        }
        confirm.disarm();
        return view(gone());
    }

    private View press(Added page, HubButton button) {
        if (button.unavailable().isPresent()) {
            confirm.disarm();
            return view(tr.translate(button.unavailable().get()));
        }
        if (!button.danger()) {
            confirm.disarm();
        } else if (!confirm.confirmed(button.id())) {
            return view(tr.t("controlcore.hub.confirm", "button", tr.translate(button.label())));
        }
        return run(page, button.id(), Optional.empty());
    }

    private View run(Added page, String elementId, Optional<String> value) {
        HubReply reply = pages.click(page, new HubClick(player, page.page().id(), elementId, value));
        publisher.publish(new HubButtonPressed(player, page.page().id(), elementId));
        Optional<ControlPanelTab> builtIn =
                reply.openPage().flatMap(HubMenu::tab).filter(mayOpen);
        if (builtIn.isPresent()) {
            show("");
            return new View("", "", List.of(), tr.translate(reply.notice()), builtIn);
        }
        reply.openPage().filter(next -> pages.find(player, next).isPresent()).ifPresent(this::show);
        return view(tr.translate(reply.notice()));
    }

    private void show(String id) {
        confirm.disarm();
        openCards.clear();
        pageId = id;
    }

    private View close(String notice) {
        show("");
        return new View("", "", List.of(), notice, Optional.empty());
    }

    private View view(String notice) {
        Optional<Added> page = pages.find(player, pageId);
        if (page.isEmpty()) {
            return close(notice.isEmpty() ? gone() : notice);
        }
        Result<List<HubElement>> content = pages.read(player, page.get());
        if (content.isFailure()) {
            HubElement error = HubElement.Empty.of("error", Text.of(tr.error(content.error())));
            return new View(pageId, openCard(), List.of(error), "", Optional.empty());
        }
        List<HubElement> elements = shown(content.value());
        return new View(pageId, openCard(), elements, notice, Optional.empty());
    }

    /** The elements of the open card, or of the last one before it that is still there. */
    private List<HubElement> shown(List<HubElement> content) {
        List<HubElement> elements = content;
        for (int depth = 0; depth < openCards.size(); depth++) {
            Optional<List<HubElement>> details = detailsOf(openCards.get(depth), elements);
            if (details.isEmpty()) {
                openCards.subList(depth, openCards.size()).clear();
                break;
            }
            elements = details.get();
        }
        return elements;
    }

    private static Optional<List<HubElement>> detailsOf(String cardId, List<HubElement> elements) {
        for (HubElement element : elements) {
            if (element instanceof HubElement.CardGrid grid
                    && grid.cards().stream().anyMatch(card -> card.id().equals(cardId))) {
                return Optional.ofNullable(grid.details().get(cardId));
            }
        }
        return Optional.empty();
    }

    private static boolean isControl(HubElement element) {
        return element instanceof HubElement.Toggle
                || element instanceof HubElement.Slider
                || element instanceof HubElement.Dropdown
                || element instanceof HubElement.Field;
    }

    private static boolean takes(HubElement control, String value) {
        if (control instanceof HubElement.Toggle) {
            return value.equals("true") || value.equals("false");
        }
        if (control instanceof HubElement.Slider slider) {
            try {
                double number = Double.parseDouble(value);
                return number >= slider.min() && number <= slider.max();
            } catch (NumberFormatException e) {
                return false;
            }
        }
        if (control instanceof HubElement.Dropdown dropdown) {
            return dropdown.options().containsKey(value);
        }
        return control instanceof HubElement.Field field && value.length() <= field.maxLength();
    }

    private String gone() {
        return tr.t("controlcore.hub.gone");
    }
}
