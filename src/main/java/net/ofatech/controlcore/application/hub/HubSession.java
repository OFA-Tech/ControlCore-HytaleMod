package net.ofatech.controlcore.application.hub;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Result;

/** One player on the pages that mods add. Every click reads the page and the player's right to it again. */
public final class HubSession implements HubView {

    static final String MOD_HUB = HubMenu.id(ControlPanelTab.MOD_HUB);

    private static final long CONFIRM_MILLIS = 10_000;
    private static final String PIN = "pin:";

    private final PlayerId player;
    private final HubPages pages;
    private final Predicate<ControlPanelTab> mayOpen;
    private final SettingsEditor settings;
    private final Translator tr;
    private final EventPublisher publisher;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);
    private final List<String> openCards = new ArrayList<>();
    private String pageId = MOD_HUB;
    private boolean cameFromModHub;

    /** @param settings the settings with this player's rights; pinning goes through it */
    public HubSession(
            PlayerId player,
            HubPages pages,
            Predicate<ControlPanelTab> mayOpen,
            SettingsEditor settings,
            Translator tr,
            EventPublisher publisher) {
        this.player = player;
        this.pages = pages;
        this.mayOpen = mayOpen;
        this.settings = settings;
        this.tr = tr;
        this.publisher = publisher;
    }

    @Override
    public String pageId() {
        return pageId;
    }

    @Override
    public View current() {
        return view("");
    }

    @Override
    public View open(String id) {
        cameFromModHub = false;
        show(pages.find(player, id).map(added -> added.page().id()).orElse(id));
        return view("");
    }

    @Override
    public View back() {
        confirm.disarm();
        if (!openCards.isEmpty()) {
            openCards.removeLast();
        } else if (cameFromModHub) {
            return open(MOD_HUB);
        }
        return view("");
    }

    @Override
    public List<MenuEntry> pinned() {
        return pages.seenBy(player)
                .filter(added -> pages.isPinned(added.page().id()))
                .map(added -> new MenuEntry(
                        added.page().id(), added.page().name(), added.page().icon(), pages.orderOf(added), 0))
                .toList();
    }

    @Override
    public Optional<View> click(String drawnPage, String drawnCard, String elementId, Optional<String> value) {
        return drawnPage.equals(pageId) && drawnCard.equals(openCard())
                ? Optional.of(click(elementId, value))
                : Optional.empty();
    }

    private String openCard() {
        return openCards.isEmpty() ? "" : openCards.getLast();
    }

    private View click(String elementId, Optional<String> value) {
        if (pageId.equals(MOD_HUB)) {
            return clickInModHub(elementId);
        }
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
                Optional<String> taken = value.flatMap(text -> taken(element, text));
                return taken.isPresent()
                        ? run(page.get(), elementId, taken)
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

    private View clickInModHub(String elementId) {
        confirm.disarm();
        boolean pin = elementId.startsWith(PIN);
        Optional<Added> page = pages.find(player, pin ? elementId.substring(PIN.length()) : elementId);
        if (page.isEmpty()) {
            return view(gone());
        }
        String id = page.get().page().id();
        if (!pin) {
            show(id);
            cameFromModHub = true;
            return view("");
        }
        return view(settings.write(HubPages.pinSetting(id), Optional.empty(), Boolean.toString(!pages.isPinned(id)))
                .fold(saved -> "", tr::error));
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
        if (builtIn.filter(tab -> tab == ControlPanelTab.MOD_HUB).isPresent()) {
            open(MOD_HUB);
            return view(tr.translate(reply.notice()));
        }
        if (builtIn.isPresent()) {
            show("");
            return new View("", "", Text.of(""), List.of(), tr.translate(reply.notice()), builtIn, false);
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
        return new View("", "", Text.of(""), List.of(), notice, Optional.empty(), false);
    }

    private View view(String notice) {
        if (pageId.equals(MOD_HUB)) {
            Text name = HubMenu.entry(ControlPanelTab.MOD_HUB, 0).name();
            return new View(MOD_HUB, "", name, overview(), notice, Optional.empty(), false);
        }
        Optional<Added> page = pages.find(player, pageId);
        if (page.isEmpty()) {
            return close(notice.isEmpty() ? gone() : notice);
        }
        Text name = page.get().page().name();
        Result<List<HubElement>> content = pages.read(player, page.get());
        if (content.isFailure()) {
            HubElement error = HubElement.Empty.of("error", Text.of(tr.error(content.error())));
            return new View(pageId, openCard(), name, List.of(error), "", Optional.empty(), canGoBack());
        }
        List<HubElement> elements = shown(content.value());
        return new View(pageId, openCard(), name, elements, notice, Optional.empty(), canGoBack());
    }

    private boolean canGoBack() {
        return cameFromModHub || !openCards.isEmpty();
    }

    /** A card for each page, under the name of its mod. */
    private List<HubElement> overview() {
        Map<String, List<Added>> byMod = new LinkedHashMap<>();
        pages.seenBy(player)
                .forEach(added -> byMod.computeIfAbsent(added.modId(), mod -> new ArrayList<>())
                        .add(added));
        if (byMod.isEmpty()) {
            return List.of(
                    HubElement.Empty.of("none", Text.key("controlcore.hub.no_pages", "No mod has added a page yet.")));
        }
        List<HubElement> elements = new ArrayList<>();
        byMod.forEach((mod, added) -> {
            elements.add(HubElement.Heading.of("mod:" + mod, pages.nameOf(mod)));
            List<HubElement.Card> cards = added.stream().map(this::card).toList();
            Map<String, List<HubElement>> opens = new LinkedHashMap<>();
            cards.forEach(card -> opens.put(card.id(), List.of()));
            elements.add(HubElement.CardGrid.of("pages:" + mod, cards).withDetails(opens));
        });
        return List.copyOf(elements);
    }

    private HubElement.Card card(Added added) {
        String id = added.page().id();
        HubElement.Card card = HubElement.Card.of(id, added.page().name(), Text.of(""));
        boolean mayPin = settings.read(HubPages.pinSetting(id), Optional.empty())
                .fold(setting -> setting.access() != SettingAccess.READ_ONLY, error -> false);
        if (!mayPin) {
            return card;
        }
        return card.withButton(HubButton.of(
                PIN + id,
                pages.isPinned(id)
                        ? Text.key("controlcore.hub.unpin", "Unpin")
                        : Text.key("controlcore.hub.pin", "Pin to menu")));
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

    /** The value as the mod gets it; empty if the control does not offer it. */
    private static Optional<String> taken(HubElement control, String value) {
        if (control instanceof HubElement.Slider slider) {
            return onStep(slider, value);
        }
        boolean offered = switch (control) {
            case HubElement.Toggle toggle -> value.equals("true") || value.equals("false");
            case HubElement.Dropdown dropdown -> dropdown.options().containsKey(value);
            case HubElement.Field field -> value.length() <= field.maxLength();
            default -> false;
        };
        return offered ? Optional.of(value) : Optional.empty();
    }

    // The game sends a slider's place as a float, so 0.1 arrives as 0.10000000149.
    private static Optional<String> onStep(HubElement.Slider slider, String value) {
        double number;
        try {
            number = Double.parseDouble(value);
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
        double slack = slider.step() / 1000;
        if (!(number >= slider.min() - slack && number <= slider.max() + slack)) {
            return Optional.empty();
        }
        BigDecimal min = BigDecimal.valueOf(slider.min());
        BigDecimal step = BigDecimal.valueOf(slider.step());
        BigDecimal last = BigDecimal.valueOf(slider.max()).subtract(min).divide(step, 0, RoundingMode.FLOOR);
        BigDecimal steps = BigDecimal.valueOf(number)
                .subtract(min)
                .divide(step, 0, RoundingMode.HALF_UP)
                .max(BigDecimal.ZERO)
                .min(last);
        return Optional.of(min.add(steps.multiply(step)).stripTrailingZeros().toPlainString());
    }

    private String gone() {
        return tr.t("controlcore.hub.gone");
    }
}
