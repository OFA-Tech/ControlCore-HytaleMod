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
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class HubPages implements HubPagesApi {

    private static final String PINNED = "pinned";

    private record Owner(String modId, String pageId) {}

    /** A page with the mod that added it, and which parts of its code failed the last time they ran. */
    record Added(String modId, HubPage page, Set<String> failing) {}

    /** What admins decide about a page. */
    private record Switches(Setting<Boolean> enabled, Setting<Boolean> pinned, Setting<Integer> order) {}

    private final AddonTable<Added> table;
    private final SettingsRegistry settings;
    private final ModNames modNames;
    private final Log log;
    private final Map<String, Switches> switches = new ConcurrentHashMap<>();
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    public HubPages(ClashesService clashes, SettingsRegistry settings, ModNames modNames, Log log) {
        this.table = clashes.table("controlcore:hub-pages", Text.key("controlcore.hub.pages", "Hub pages"));
        this.settings = settings;
        this.modNames = modNames;
        this.log = log;
    }

    @Override
    public Subscription register(String modId, int priority, HubPage page) {
        Owner owner =
                new Owner(folded(Guard.notBlank(modId, "modId")), page(page).id());
        define(page);
        Subscription entry =
                table.put(modId, page.id(), priority, new Added(owner.modId(), page, ConcurrentHashMap.newKeySet()));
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
        return sorted().map(Added::page).toList();
    }

    private Stream<Added> sorted() {
        return table.all().values().stream()
                .sorted(Comparator.comparingInt((Added added) ->
                                switches.get(added.page().id()).order().get())
                        .thenComparing(added -> added.page().id()));
    }

    @Override
    public List<HubPage> visibleTo(PlayerId player) {
        Guard.notNull(player, "player");
        return seenBy(player).map(Added::page).toList();
    }

    Stream<Added> seenBy(PlayerId player) {
        return sorted().filter(added -> maySee(player, added));
    }

    int orderOf(Added added) {
        return switches.get(added.page().id()).order().get();
    }

    Text nameOf(String modId) {
        return modNames.of(modId);
    }

    static SettingId pinSetting(String pageId) {
        return SettingId.of("controlcore:" + settingKey(pageId, PINNED));
    }

    private static String settingKey(String pageId, String key) {
        return "hub-page." + pageId.replace(':', '.') + "." + key;
    }

    @Override
    public Result<List<HubElement>> content(PlayerId player, String pageId) {
        Guard.notNull(player, "player");
        return find(player, pageId).map(page -> read(player, page)).orElseGet(() -> HubMenu.unknownPage(pageId));
    }

    /** The page, if this player may see it now. */
    Optional<Added> find(PlayerId player, String pageId) {
        return table.find(pageId).filter(added -> maySee(player, added));
    }

    @Override
    public boolean isEnabled(String pageId) {
        return table.find(pageId)
                .map(added -> switches.get(added.page().id()).enabled().get())
                .orElse(false);
    }

    @Override
    public Result<Void> setEnabled(String pageId, boolean enabled) {
        return change(pageId, page -> page.enabled().set(enabled));
    }

    @Override
    public boolean isPinned(String pageId) {
        return table.find(pageId)
                .map(added -> switches.get(added.page().id()).pinned().get())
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

    private boolean maySee(PlayerId player, Added added) {
        return switches.get(added.page().id()).enabled().get()
                && ask(added, "visibleTo", () -> added.page().visibleTo().test(player))
                        .orElse(false);
    }

    Result<List<HubElement>> read(PlayerId player, Added added) {
        return ask(added, "content", () -> List.copyOf(added.page().content().apply(player)))
                .map(elements -> checked(added.page(), elements))
                .orElseGet(() -> Result.failure(Error.unavailable("Hub.PageFailed", problem(added))));
    }

    HubReply click(Added added, HubClick click) {
        return ask(added, "onClick", () -> added.page().onClick().apply(click))
                .orElseGet(() -> HubReply.of(problem(added)));
    }

    /** Runs a mod's code. Empty if it failed or gave nothing; the log says so once, until that part works again. */
    private <T> Optional<T> ask(Added added, String part, Supplier<T> code) {
        try {
            T answer = Guard.notNull(code.get(), part);
            added.failing().remove(part);
            return Optional.of(answer);
        } catch (RuntimeException | LinkageError e) {
            if (added.failing().add(part)) {
                log.error("Hub page " + added.page().id() + " of " + added.modId() + " failed in " + part, e);
            }
            return Optional.empty();
        }
    }

    private Text problem(Added added) {
        return Text.key(
                        "controlcore.errors.hub.page_failed",
                        "{mod} has a problem with this page. The server log says more.")
                .with("mod", modNames.of(added.modId()).fallbackText());
    }

    private static Result<List<HubElement>> checked(HubPage page, List<HubElement> elements) {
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
                .map(added -> change.apply(switches.get(added.page().id())))
                .orElseGet(() -> HubMenu.unknownPage(pageId));
    }

    private void defineWinner(String pageId) {
        table.find(pageId).map(Added::page).ifPresent(this::define);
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
                                PINNED,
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
        Result<Setting<T>> result = settings.register(
                SettingDefinition.server("controlcore", settingKey(page.id(), key), type, defaultValue)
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
