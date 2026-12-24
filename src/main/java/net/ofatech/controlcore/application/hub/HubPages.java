package net.ofatech.controlcore.application.hub;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class HubPages implements HubPagesApi {

    private record Owner(String modId, String pageId) {}

    /** What admins decide about a page. */
    private record Switches(Setting<Boolean> enabled, Setting<Boolean> pinned, Setting<Integer> order) {}

    private final AddonTable<HubPage> table;
    private final SettingsRegistry settings;
    private final Map<String, Switches> switches = new ConcurrentHashMap<>();
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    public HubPages(ClashesService clashes, SettingsRegistry settings) {
        this.table = clashes.table("controlcore:hub-pages", Text.key("controlcore.hub.pages", "Hub pages"));
        this.settings = settings;
    }

    @Override
    public Subscription register(String modId, int priority, HubPage page) {
        Owner owner =
                new Owner(folded(Guard.notBlank(modId, "modId")), page(page).id());
        define(page);
        Subscription entry = table.put(modId, page.id(), priority, page);
        registered.put(owner, entry);
        defineWinner(page.id());
        return () -> {
            registered.remove(owner, entry);
            entry.close();
            defineWinner(page.id());
        };
    }

    @Override
    public void unregister(String modId, String pageId) {
        Subscription entry = registered.remove(new Owner(folded(modId), folded(pageId)));
        if (entry != null) {
            entry.close();
            defineWinner(pageId);
        }
    }

    @Override
    public List<HubPage> all() {
        return table.all().values().stream()
                .sorted(Comparator.comparingInt((HubPage page) ->
                                switches.get(page.id()).order().get())
                        .thenComparing(HubPage::id))
                .toList();
    }

    @Override
    public List<HubPage> visibleTo(PlayerId player) {
        Guard.notNull(player, "player");
        return all().stream().filter(page -> maySee(player, page)).toList();
    }

    @Override
    public Result<List<HubElement>> content(PlayerId player, String pageId) {
        Guard.notNull(player, "player");
        return find(player, pageId).map(page -> read(player, page)).orElseGet(() -> HubMenu.unknownPage(pageId));
    }

    /** The page, if this player may see it now. */
    Optional<HubPage> find(PlayerId player, String pageId) {
        return table.find(pageId).filter(page -> maySee(player, page));
    }

    @Override
    public boolean isEnabled(String pageId) {
        return table.find(pageId)
                .map(page -> switches.get(page.id()).enabled().get())
                .orElse(false);
    }

    @Override
    public Result<Void> setEnabled(String pageId, boolean enabled) {
        return change(pageId, page -> page.enabled().set(enabled));
    }

    @Override
    public boolean isPinned(String pageId) {
        return table.find(pageId)
                .map(page -> switches.get(page.id()).pinned().get())
                .orElse(false);
    }

    @Override
    public Result<Void> setPinned(String pageId, boolean pinned) {
        return change(pageId, page -> page.pinned().set(pinned));
    }

    @Override
    public Result<Void> setOrder(String pageId, int order) {
        return change(pageId, page -> page.order().set(order));
    }

    private boolean maySee(PlayerId player, HubPage page) {
        return switches.get(page.id()).enabled().get() && page.visibleTo().test(player);
    }

    Result<List<HubElement>> read(PlayerId player, HubPage page) {
        List<HubElement> elements = List.copyOf(page.content().apply(player));
        return usedTwice(elements, new HashSet<>())
                .<Result<List<HubElement>>>map(id -> Result.failure(Error.validation(
                        "Hub.DuplicateElement",
                        Text.key(
                                        "controlcore.errors.hub.duplicate_element",
                                        "Page {page} uses the element id {element} more than once.")
                                .with("page", page.id(), "element", id))))
                .orElseGet(() -> Result.success(elements));
    }

    /** Counts what the cards open too: a click only carries the id, so the mod could not tell two of them apart. */
    private static Optional<String> usedTwice(List<HubElement> elements, Set<String> seen) {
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

    private Result<Void> change(String pageId, Function<Switches, Result<Void>> change) {
        return table.find(pageId)
                .map(page -> change.apply(switches.get(page.id())))
                .orElseGet(() -> HubMenu.unknownPage(pageId));
    }

    private void defineWinner(String pageId) {
        table.find(pageId).ifPresent(this::define);
    }

    private void define(HubPage page) {
        switches.put(
                page.id(),
                new Switches(
                        setting(
                                page,
                                "enabled",
                                SettingType.bool(),
                                true,
                                Text.key("controlcore.hub.page.enabled.name", "Show this page"),
                                Text.key(
                                        "controlcore.hub.page.enabled.desc",
                                        "Off hides the page {page} from everyone.")),
                        setting(
                                page,
                                "pinned",
                                SettingType.bool(),
                                false,
                                Text.key("controlcore.hub.page.pinned.name", "Pin to the menu"),
                                Text.key(
                                        "controlcore.hub.page.pinned.desc",
                                        "Gives the page {page} its own entry in the menu on the left.")),
                        setting(
                                page,
                                "order",
                                SettingType.integer(Integer.MIN_VALUE, Integer.MAX_VALUE),
                                page.order(),
                                Text.key("controlcore.hub.page.order.name", "Place"),
                                Text.key(
                                        "controlcore.hub.page.order.desc",
                                        "Where the page {page} comes. Lower comes first."))));
    }

    private <T> Setting<T> setting(
            HubPage page, String key, SettingType<T> type, T defaultValue, Text name, Text description) {
        Result<Setting<T>> result = settings.register(SettingDefinition.server(
                        "controlcore", "hub-page." + page.id().replace(':', '.') + "." + key, type, defaultValue)
                .named(name)
                .describedAs(description.with("page", page.id()))
                .inCategory(page.name()));
        if (result.isFailure()) {
            throw new DomainException(result.error().description());
        }
        return result.value();
    }

    private static HubPage page(HubPage page) {
        return Guard.notNull(page, "page");
    }

    private static String folded(String id) {
        return id.strip().toLowerCase(Locale.ROOT);
    }
}
