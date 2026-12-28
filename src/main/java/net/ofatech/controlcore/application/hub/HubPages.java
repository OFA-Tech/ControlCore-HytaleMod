package net.ofatech.controlcore.application.hub;

import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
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

    static final String ENABLED = "enabled";
    static final String PINNED = "pinned";
    static final String ORDER = "order";

    private record Owner(String modId, String pageId) {}

    record Added(String modId, HubPage page, ModCode code) {}

    /** What admins decide about a page. */
    private record Switches(Setting<Boolean> enabled, Setting<Boolean> pinned, Setting<Integer> order) {}

    private final AddonTable<Added> table;
    private final SettingsRegistry settings;
    private final ModNames modNames;
    private final HubExtensions extensions;
    private final Log log;
    private final HubLater later;
    private final Map<String, Switches> switches = new ConcurrentHashMap<>();
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    private final ActingPlayers acting;

    public HubPages(
            ClashesService clashes,
            SettingsRegistry settings,
            ModNames modNames,
            HubExtensions extensions,
            Log log,
            HubLater later,
            ActingPlayers acting) {
        this.later = later;
        this.acting = acting;
        this.table = clashes.table("controlcore:hub-pages", Text.key("controlcore.hub.pages", "Hub pages"));
        this.settings = settings;
        this.modNames = modNames;
        this.extensions = extensions;
        this.log = log;
    }

    @Override
    public HubPagesApi actingFor(PlayerId player) {
        return new ActingPages(this, acting.of(player));
    }

    @Override
    public Subscription register(String modId, int priority, HubPage page) {
        Owner owner =
                new Owner(folded(Guard.notBlank(modId, "modId")), page(page).id());
        define(owner.modId(), page);
        ModCode code = code(owner.modId(), page);
        Subscription put = table.put(modId, page.id(), priority, new Added(owner.modId(), page, code));
        Subscription entry = () -> {
            code.stop();
            put.close();
        };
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

    Stream<Added> sorted() {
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

    public HubLater later() {
        return later;
    }

    HubExtensions extensions() {
        return extensions;
    }

    Optional<Added> added(String pageId) {
        return table.find(pageId);
    }

    static SettingId settingId(String pageId, String key) {
        return SettingId.of("controlcore:" + settingKey(pageId, key));
    }

    private static String settingKey(String pageId, String key) {
        return "hub-page." + pageId.replace(':', '.') + "." + key;
    }

    @Override
    public Result<List<HubElement>> content(PlayerId player, String pageId) {
        Guard.notNull(player, "player");
        return find(player, pageId)
                .map(page -> read(player, page).map(HubContent::elements))
                .orElseGet(() -> HubMenu.unknownPage(pageId));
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
                && added.code()
                        .ask("visibleTo", () -> added.page().visibleTo().test(player))
                        .orElse(false);
    }

    /** What is on a page, with what other mods change on it. */
    Result<HubContent> read(PlayerId player, Added added) {
        return added.code()
                .ask("content", () -> List.copyOf(added.page().content().apply(player)))
                .map(elements -> checked(added.page(), elements))
                .orElseGet(() -> Result.failure(
                        Error.unavailable("Hub.PageFailed", added.code().problem())))
                .map(elements -> extensions.apply(player, added.page().id(), elements));
    }

    HubReply click(Added added, HubClick click) {
        return added.code()
                .ask("onClick", () -> added.page().onClick().apply(click))
                .orElseGet(() -> HubReply.refused(added.code().problem()));
    }

    private ModCode code(String modId, HubPage page) {
        return new ModCode("Hub page " + page.id(), modId, modNames, log);
    }

    private static Result<List<HubElement>> checked(HubPage page, List<HubElement> elements) {
        return HubContent.usedTwice(elements, new HashSet<>())
                .<Result<List<HubElement>>>map(id -> Result.failure(Error.validation(
                        "Hub.DuplicateElement",
                        Text.key(
                                        "controlcore.errors.hub.duplicate_element",
                                        "Page {page} uses the element id {element} more than once.")
                                .with("page", page.id(), "element", id))))
                .orElseGet(() -> Result.success(elements));
    }

    private Result<Void> change(String pageId, Function<Switches, Result<Void>> change) {
        return table.find(pageId)
                .map(added -> change.apply(switches.get(added.page().id())))
                .orElseGet(() -> HubMenu.unknownPage(pageId));
    }

    private void defineWinner(String pageId) {
        table.find(pageId).ifPresent(added -> define(added.modId(), added.page()));
    }

    private void define(String modId, HubPage page) {
        switches.put(
                page.id(),
                new Switches(
                        setting(
                                modId,
                                page,
                                ENABLED,
                                SettingType.bool(),
                                true,
                                Text.key("controlcore.hub.page.enabled.name", "Show this page"),
                                Text.key(
                                        "controlcore.hub.page.enabled.desc",
                                        "Off hides the page {page} from everyone.")),
                        setting(
                                modId,
                                page,
                                PINNED,
                                SettingType.bool(),
                                false,
                                Text.key("controlcore.hub.page.pinned.name", "Pin to the menu"),
                                Text.key(
                                        "controlcore.hub.page.pinned.desc",
                                        "Gives the page {page} its own entry in the menu on the left.")),
                        setting(
                                modId,
                                page,
                                ORDER,
                                SettingType.integer(Integer.MIN_VALUE, Integer.MAX_VALUE),
                                page.order(),
                                Text.key("controlcore.hub.page.order.name", "Place"),
                                Text.key(
                                        "controlcore.hub.page.order.desc",
                                        "Where the page {page} comes. Lower comes first."))));
    }

    private <T> Setting<T> setting(
            String modId, HubPage page, String key, SettingType<T> type, T defaultValue, Text name, Text description) {
        Result<Setting<T>> result = settings.register(
                SettingDefinition.server("controlcore", settingKey(page.id(), key), type, defaultValue)
                        .named(name)
                        .describedAs(description.with("page", page.id()))
                        .inCategory(page.name()),
                modNames.of(modId));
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
