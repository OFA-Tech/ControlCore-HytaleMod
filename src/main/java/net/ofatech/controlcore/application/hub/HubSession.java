package net.ofatech.controlcore.application.hub;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.avatar.AvatarService;
import net.ofatech.controlcore.application.hub.HubPages.Added;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.settings.SettingAccess;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.result.Result;

/** One player on the pages that mods add. Every click reads the page and the player's right to it again. */
public final class HubSession implements HubView {

    static final String MOD_HUB = HubMenu.id(ControlPanelTab.MOD_HUB);
    static final String HOME = HubMenu.id(ControlPanelTab.HOME);
    private static final String LAND = HubMenu.id(ControlPanelTab.LAND);
    private static final String PEOPLE = HubMenu.id(ControlPanelTab.PEOPLE);
    private static final String WORLD = HubMenu.id(ControlPanelTab.WORLD);
    private static final String GUIDE = HubMenu.id(ControlPanelTab.GUIDE);

    private static final long CONFIRM_MILLIS = 10_000;
    private static final String PIN = "pin:";
    private static final Function<HubClick, HubReply> CLICK_NOTHING = click -> HubReply.none();

    /**
     * A page as it is now.
     *
     * @param onClick for what no extension put there
     */
    private record Page(
            Text name, Result<HubContent> content, Function<HubClick, HubReply> onClick, Map<String, String> places) {

        private Page(Text name, Result<HubContent> content, Function<HubClick, HubReply> onClick) {
            this(name, content, onClick, Map.of());
        }
    }

    private final PlayerId player;
    private final HubPages pages;
    private final HomePage home;
    private final ProfileFactsService profiles;
    private final AvatarService avatars;
    private final LandPage land;
    private final PeoplePage people;
    private final WorldPage world;
    private final GuidePage guide;
    private final Predicate<ControlPanelTab> mayOpen;
    private final SettingsEditor settings;
    private final Translator tr;
    private final EventPublisher publisher;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);
    private final List<String> openCards = new ArrayList<>();
    private String pageId = MOD_HUB;
    private boolean cameFromModHub;
    /** What was typed and not sent, by field id, for the page or card at {@link #typedPlace}. Memory only. */
    private final Map<String, Typed> typed = new HashMap<>();

    private String typedPlace = "";
    private List<HubElement> drawn = List.of();

    /** @param settings the settings with this player's rights; pinning goes through it */
    public HubSession(
            PlayerId player,
            HubPages pages,
            HomePage home,
            ProfileFactsService profiles,
            AvatarService avatars,
            LandPage land,
            PeoplePage people,
            WorldPage world,
            GuidePage guide,
            Predicate<ControlPanelTab> mayOpen,
            SettingsEditor settings,
            Translator tr,
            EventPublisher publisher) {
        this.player = player;
        this.pages = pages;
        this.home = home;
        this.profiles = profiles;
        this.avatars = avatars;
        this.land = land;
        this.people = people;
        this.world = world;
        this.guide = guide;
        this.mayOpen = mayOpen;
        this.settings = settings;
        this.tr = tr;
        this.publisher = publisher;
    }

    /** @param over the field's value when it was typed; a mod that changed it since wins */
    private record Typed(String text, String over) {}

    @Override
    public void typed(String drawnPage, String drawnCard, String fieldId, String text) {
        if (!drawnPage.equals(pageId) || !drawnCard.equals(openCard()) || !typedPlace.equals(place())) {
            return;
        }
        // The last drawn elements, so that typing does not run the mod's page builder.
        drawn.stream()
                .filter(element -> element.id().equals(fieldId))
                .findFirst()
                .ifPresent(element -> {
                    if (element instanceof HubElement.Field field) {
                        String cut = text.substring(0, Math.min(text.length(), field.maxLength()));
                        typed.put(fieldId, new Typed(cut, field.value()));
                    }
                });
    }

    private String place() {
        return pageId + "\n" + openCard();
    }

    private HubElement keepTyped(HubElement element) {
        if (element instanceof HubElement.Field field) {
            Typed kept = typed.get(field.id());
            if (kept != null && kept.over().equals(field.value())) {
                return new HubElement.Field(
                        field.id(), field.label(), kept.text(), field.maxLength(), field.submitLabel());
            }
            typed.remove(field.id());
        }
        return element;
    }

    @Override
    public String pageId() {
        return pageId;
    }

    @Override
    public View current() {
        return late().orElseGet(
                        () -> view(pages.later().waitingNotice(player, pageId).orElse("")));
    }

    @Override
    public boolean pending(String elementId) {
        return pages.later().isWaiting(player, pageId, elementId);
    }

    @Override
    public boolean go(String id) {
        if (pages.find(player, id).isEmpty()) {
            return !open(id).closed();
        }
        cameFromModHub = false;
        show(pages.find(player, id).get().page().id());
        return true;
    }

    @Override
    public View open(String id) {
        cameFromModHub = false;
        show(HubMenu.tab(id)
                .map(HubMenu::id)
                .or(() -> HubMenu.profileOf(id).map(shown -> HubMenu.profile(shown.toString())))
                .or(() -> pages.find(player, id).map(added -> added.page().id()))
                .orElse(id));
        return view("");
    }

    @Override
    public View back() {
        confirm.disarm();
        if (inGuide() && guide.canGoBack()) {
            // The Guide keeps where the player is itself, so Back is a move inside it.
            guide.back();
        } else if (!openCards.isEmpty()) {
            openCards.removeLast();
        } else if (cameFromModHub) {
            return open(MOD_HUB);
        } else if (showsExtras()) {
            return leave("");
        }
        return view("");
    }

    @Override
    public boolean hasExtras(String id) {
        Optional<PlayerId> profile = HubMenu.profileOf(id);
        if (profile.isPresent()) {
            return profiles.find(player, profile.get()).isPresent();
        }
        return HubMenu.tab(id)
                .filter(tab -> !isDrawnHere(tab))
                // First, because mayOpen builds the whole panel content and nearly no page has extensions.
                .filter(tab -> pages.extensions().anyActiveOn(HubMenu.id(tab)))
                .filter(mayOpen)
                .map(tab -> !extras(HubMenu.id(tab)).elements().isEmpty())
                .orElse(false);
    }

    @Override
    public int waiting() {
        return home.waitingFor(player);
    }

    @Override
    public Map<String, Text> timesLeft() {
        return pageId.equals(HOME) ? home.timesLeft(player) : Map.of();
    }

    @Override
    public boolean showsHeads() {
        return home.showsHeads();
    }

    @Override
    public CompletionStage<Optional<Avatar>> picture(PlayerId of, AvatarRequest.Shot shot) {
        return avatars.forScreen(player, of, shot);
    }

    @Override
    public boolean isFavourite(SettingId setting) {
        return home.favourites().has(player, setting);
    }

    @Override
    public String toggleFavourite(SettingId setting) {
        FavouriteService favourites = home.favourites();
        return (isFavourite(setting)
                        ? favourites.remove(player, setting.toString())
                        : favourites.add(player, setting.toString()))
                .fold(done -> "", tr::error);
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

    private Optional<Page> page() {
        if (pageId.equals(MOD_HUB)) {
            HubContent content = pages.extensions().apply(player, MOD_HUB, overview());
            return Optional.of(new Page(nameOf(ControlPanelTab.MOD_HUB), Result.success(content), CLICK_NOTHING));
        }
        if (pageId.equals(HOME)) {
            HomePage.Shown shown = home.read(player, () -> world.mayOpen());
            HubContent content = pages.extensions().apply(player, HOME, shown.elements());
            return Optional.of(
                    new Page(nameOf(ControlPanelTab.HOME), Result.success(content), shown.onClick(), shown.places()));
        }
        if (pageId.equals(LAND)) {
            HomePage.Shown shown = land.read();
            HubContent content = pages.extensions().apply(player, LAND, shown.elements());
            return Optional.of(new Page(nameOf(ControlPanelTab.LAND), Result.success(content), shown.onClick()));
        }
        if (pageId.equals(PEOPLE)) {
            HomePage.Shown shown = people.read();
            HubContent content = pages.extensions().apply(player, PEOPLE, shown.elements());
            return Optional.of(new Page(nameOf(ControlPanelTab.PEOPLE), Result.success(content), shown.onClick()));
        }
        if (pageId.equals(WORLD)) {
            // The right is Hytale's, asked again on each draw and each click.
            if (!world.mayOpen()) {
                return Optional.empty();
            }
            HomePage.Shown shown = world.read();
            HubContent content = pages.extensions().apply(player, WORLD, shown.elements());
            return Optional.of(new Page(nameOf(ControlPanelTab.WORLD), Result.success(content), shown.onClick()));
        }
        if (pageId.equals(GUIDE)) {
            // Nothing to read, so nothing to open; the answer is the same as for a page that is gone.
            if (!guide.mayOpen()) {
                return Optional.empty();
            }
            HomePage.Shown shown = guide.read();
            HubContent content = pages.extensions().apply(player, GUIDE, shown.elements());
            return Optional.of(new Page(nameOf(ControlPanelTab.GUIDE), Result.success(content), shown.onClick()));
        }
        Optional<PlayerId> profile = HubMenu.profileOf(pageId);
        if (profile.isPresent()) {
            return profiles.find(player, profile.get())
                    .map(shown -> new Page(
                            profiles.title(profile.get()),
                            Result.success(new HubContent(shown.elements(), Map.of())),
                            shown.onClick()));
        }
        if (showsExtras()) {
            return HubMenu.tab(pageId)
                    .filter(tab -> hasExtras(pageId))
                    .map(tab -> new Page(nameOf(tab), Result.success(extras(pageId)), CLICK_NOTHING));
        }
        return pages.find(player, pageId)
                .map(added ->
                        new Page(added.page().name(), pages.read(player, added), click -> pages.click(added, click)));
    }

    /** What mods add to one of ControlCore's own pages. It is a page of its own, behind a button on the real one. */
    private HubContent extras(String id) {
        return pages.extensions().apply(player, id, List.of());
    }

    private boolean showsExtras() {
        return pageBelow().filter(tab -> !isDrawnHere(tab)).isPresent();
    }

    /** The built-in page that this one belongs to. */
    private Optional<ControlPanelTab> pageBelow() {
        return HubMenu.profileOf(pageId).isPresent() ? Optional.of(ControlPanelTab.PLAYERS) : HubMenu.tab(pageId);
    }

    /** These are drawn from elements, so what mods add to them is on the page itself. */
    private static boolean isDrawnHere(ControlPanelTab tab) {
        return tab == ControlPanelTab.HOME
                || tab == ControlPanelTab.MOD_HUB
                || tab == ControlPanelTab.LAND
                || tab == ControlPanelTab.PEOPLE
                || tab == ControlPanelTab.WORLD
                || tab == ControlPanelTab.GUIDE;
    }

    private static Text nameOf(ControlPanelTab tab) {
        return HubMenu.entry(tab, 0).name();
    }

    private View click(String elementId, Optional<String> value) {
        if (pending(elementId)) {
            confirm.disarm();
            return view(tr.t("controlcore.hub.still_working"));
        }
        Optional<Page> page = page();
        if (page.isEmpty()) {
            return leave(gone());
        }
        if (page.get().content().isFailure()) {
            return view("");
        }
        HubContent content = page.get().content().value();
        Optional<HubExtensions.Added> from = content.addedBy(elementId);
        // Our own element ids name players and claims, so no mod hears those.
        boolean told = from.isPresent() || pageBelow().isEmpty();
        if (pageId.equals(MOD_HUB) && from.isEmpty()) {
            return clickInModHub(elementId);
        }
        Function<HubClick, HubReply> onClick = from.<Function<HubClick, HubReply>>map(
                        added -> click -> pages.extensions().click(added, click))
                .orElse(page.get().onClick());
        for (HubElement element : shown(content.elements())) {
            if (element.id().equals(elementId) && isControl(element)) {
                confirm.disarm();
                Optional<String> taken = value.flatMap(text -> taken(element, text));
                return taken.isPresent()
                        ? run(onClick, elementId, taken, told)
                        : view(tr.t("controlcore.hub.value_refused"));
            }
            if (element instanceof HubElement.CardGrid grid && grid.details().containsKey(elementId)) {
                confirm.disarm();
                openCards.add(elementId);
                return view("");
            }
            for (HubButton button : HubContent.buttonsOf(element)) {
                if (button.id().equals(elementId)) {
                    return press(onClick, button, told);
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
        return view(settings.write(
                        HubPages.settingId(id, HubPages.PINNED),
                        Optional.empty(),
                        Boolean.toString(!pages.isPinned(id)))
                .fold(saved -> "", tr::error));
    }

    private View press(Function<HubClick, HubReply> onClick, HubButton button, boolean told) {
        if (button.unavailable().isPresent()) {
            confirm.disarm();
            return view(tr.translate(button.unavailable().get()));
        }
        if (!button.danger()) {
            confirm.disarm();
        } else if (!confirm.confirmed(button.id())) {
            return view(tr.t("controlcore.hub.confirm", "button", tr.translate(button.label())));
        }
        return run(onClick, button.id(), Optional.empty(), told);
    }

    private View run(Function<HubClick, HubReply> onClick, String elementId, Optional<String> value, boolean told) {
        String clicked = pageId;
        HubClick click = new HubClick(player, clicked, elementId, value);
        HubLater.Call call = HubLater.begin(click);
        HubReply reply;
        try {
            reply = onClick.apply(click);
        } finally {
            HubLater.end();
        }
        if (told) {
            publisher.publish(new HubButtonPressed(player, clicked, elementId));
        }
        Optional<String> waiting = pages.later().await(call, clicked, elementId, tr, reply);
        if (waiting.isEmpty()) {
            if (!reply.refused()) {
                typed.remove(elementId);
            }
            return answered(reply);
        }
        View shown = follow(reply, waiting.get());
        // The stage may have been complete already.
        return late().orElse(shown);
    }

    /** All notices of the answers not yet drawn; the last page asked for wins. */
    private Optional<View> late() {
        List<Map.Entry<String, HubReply>> answers = pages.later().take(player, pageId);
        answers.stream()
                .filter(answer -> !answer.getValue().refused())
                .forEach(answer -> typed.remove(answer.getKey()));
        List<HubReply> replies = answers.stream().map(Map.Entry::getValue).toList();
        if (replies.isEmpty()) {
            return Optional.empty();
        }
        String notice = replies.stream()
                .map(reply -> tr.translate(reply.notice()))
                .filter(text -> !text.isEmpty())
                .collect(Collectors.joining(" "));
        HubReply last = replies.stream()
                .filter(reply -> reply.openPage().isPresent())
                .reduce((first, next) -> next)
                .orElse(replies.getLast());
        return Optional.of(follow(last, notice));
    }

    private View answered(HubReply reply) {
        return follow(reply, tr.translate(reply.notice()));
    }

    private View follow(HubReply reply, String notice) {
        Optional<ControlPanelTab> builtIn = reply.openPage()
                .flatMap(HubMenu::tab)
                .filter(tab -> tab == ControlPanelTab.LAND
                        || tab == ControlPanelTab.PEOPLE
                        || tab == ControlPanelTab.WORLD
                        || mayOpen.test(tab));
        if (builtIn.filter(HubSession::isDrawnHere).isPresent()) {
            open(HubMenu.id(builtIn.get()));
            return view(notice);
        }
        if (builtIn.isPresent()) {
            return goTo(builtIn.get(), notice);
        }
        reply.openPage().filter(next -> pages.find(player, next).isPresent()).ifPresent(this::show);
        return view(notice);
    }

    private void show(String id) {
        confirm.disarm();
        openCards.clear();
        pageId = id;
    }

    private View goTo(ControlPanelTab builtIn, String notice) {
        typed.clear();
        show("");
        return new View("", "", Text.of(""), List.of(), notice, Optional.of(builtIn), false);
    }

    /** From a page that is gone; what mods add to a built-in page leads back to that page. */
    private View leave(String notice) {
        Optional<ControlPanelTab> builtIn = pageBelow().filter(mayOpen);
        return builtIn.isPresent() ? goTo(builtIn.get(), notice) : close(notice.isEmpty() ? gone() : notice);
    }

    private View close(String notice) {
        typed.clear();
        show("");
        return new View("", "", Text.of(""), List.of(), notice, Optional.empty(), false);
    }

    private View view(String notice) {
        Optional<Page> page = page();
        if (page.isEmpty()) {
            return leave(notice);
        }
        Text name = page.get().name();
        Result<HubContent> content = page.get().content();
        if (content.isFailure()) {
            HubElement error = HubElement.Empty.of("error", Text.of(tr.error(content.error())));
            return new View(pageId, openCard(), name, List.of(error), "", Optional.empty(), canGoBack());
        }
        if (!typedPlace.equals(place())) {
            typed.clear();
            typedPlace = place();
        }
        drawn = shown(content.value().elements());
        List<HubElement> elements = drawn.stream().map(this::keepTyped).toList();
        return new View(
                pageId,
                openCard(),
                name,
                elements,
                notice,
                Optional.empty(),
                canGoBack(),
                page.get().places());
    }

    private boolean canGoBack() {
        return cameFromModHub || !openCards.isEmpty() || showsExtras() || inGuide() && guide.canGoBack();
    }

    private boolean inGuide() {
        return pageId.equals(GUIDE);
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
        boolean mayPin = settings.read(HubPages.settingId(id, HubPages.PINNED), Optional.empty())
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
