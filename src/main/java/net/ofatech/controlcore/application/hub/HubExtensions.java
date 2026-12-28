package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.HubExtensionsApi;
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
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class HubExtensions implements HubExtensionsApi {

    private record Owner(String modId, String extensionId) {}

    record Added(String modId, int priority, HubExtension extension, ModCode code) {}

    private static final Comparator<Added> IN_ORDER = Comparator.comparing(Added::priority)
            .reversed()
            .thenComparing(Added::modId)
            .thenComparing(added -> added.extension().id());

    private final AddonTable<Added> table;
    // Only so that a clash is listed; which replacement is used is decided when a page is read.
    private final AddonTable<HubElement> replacements;
    private final SettingsRegistry settings;
    private final ModNames modNames;
    private final Log log;
    private final Map<String, Setting<Boolean>> enabled = new ConcurrentHashMap<>();
    private final Map<Owner, Subscription> registered = new ConcurrentHashMap<>();

    private final ActingPlayers acting;

    public HubExtensions(
            ClashesService clashes, SettingsRegistry settings, ModNames modNames, Log log, ActingPlayers acting) {
        this.acting = acting;
        this.table = clashes.table(
                "controlcore:hub-extensions", Text.key("controlcore.hub.extensions", "Additions to hub pages"));
        this.replacements = clashes.table(
                "controlcore:hub-replacements",
                Text.key("controlcore.hub.replacements", "Replaced parts of hub pages"));
        this.settings = settings;
        this.modNames = modNames;
        this.log = log;
    }

    @Override
    public HubExtensionsApi actingFor(PlayerId player) {
        return new ActingExtensions(this, acting.of(player));
    }

    @Override
    public Subscription register(String modId, int priority, HubExtension extension) {
        String mod = folded(Guard.notBlank(modId, "modId"));
        String id = Guard.notNull(extension, "extension").id();
        boolean changesParts =
                !extension.hide().isEmpty() || !extension.replace().isEmpty();
        if (changesParts && HubMenu.tab(extension.pageId()).isPresent()) {
            throw new DomainException("Hub.FixedPage: " + extension.pageId()
                    + " is one of ControlCore's own pages. An extension can add to it, not hide or replace its parts.");
        }
        enabled.put(id, define(mod, extension));
        List<Subscription> entries = new ArrayList<>();
        ModCode code = new ModCode("Hub extension " + id, mod, modNames, log);
        entries.add(table.put(mod, id, priority, new Added(mod, priority, extension, code)));
        extension
                .replace()
                .forEach((element, instead) ->
                        entries.add(replacements.put(mod, extension.pageId() + "/" + element, priority, instead)));
        Subscription entry = () -> {
            code.stop();
            entries.forEach(Subscription::close);
        };
        Owner owner = new Owner(mod, id);
        Subscription before = registered.put(owner, entry);
        if (before != null) {
            before.close();
        }
        return () -> {
            registered.remove(owner, entry);
            entry.close();
        };
    }

    @Override
    public void unregister(String modId, String extensionId) {
        Subscription entry = registered.remove(new Owner(folded(modId), folded(extensionId)));
        if (entry != null) {
            entry.close();
        }
    }

    @Override
    public List<HubExtension> all() {
        return added().sorted(
                        Comparator.comparing((Added added) -> added.extension().pageId())
                                .thenComparing(IN_ORDER))
                .map(Added::extension)
                .toList();
    }

    Stream<Added> added() {
        return table.all().values().stream();
    }

    @Override
    public List<HubExtension> of(String pageId) {
        return on(pageId).map(Added::extension).toList();
    }

    private Stream<Added> on(String pageId) {
        String page = folded(pageId);
        return added().filter(added -> added.extension().pageId().equals(page)).sorted(IN_ORDER);
    }

    boolean anyActiveOn(String pageId) {
        return on(pageId).anyMatch(this::isOn);
    }

    @Override
    public boolean isEnabled(String extensionId) {
        return table.find(extensionId).filter(this::isOn).isPresent();
    }

    private boolean isOn(Added added) {
        return enabled.get(added.extension().id()).get();
    }

    @Override
    public Result<Void> setEnabled(String extensionId, boolean on) {
        return table.find(extensionId)
                .map(added -> enabled.get(added.extension().id()).set(on))
                .orElseGet(() -> Result.failure(Error.notFound(
                        "Hub.UnknownExtension",
                        Text.key("controlcore.errors.hub.unknown_extension", "There is no hub extension {extension}.")
                                .with("extension", extensionId))));
    }

    HubReply click(Added added, HubClick click) {
        return added.code()
                .ask("onClick", () -> added.extension().onClick().apply(click))
                .orElseGet(() -> HubReply.refused(added.code().problem()));
    }

    /** The page as other mods changed it. One that fails, or that repeats an id, only gets an error of its own. */
    HubContent apply(PlayerId player, String pageId, List<HubElement> own) {
        List<Added> active = on(pageId).filter(this::isOn).toList();
        Set<String> hidden = active.stream()
                .flatMap(added -> added.extension().hide().stream())
                .collect(Collectors.toSet());
        List<HubElement> kept =
                own.stream().filter(element -> !hidden.contains(element.id())).toList();
        List<HubElement> elements = new ArrayList<>();
        Map<String, Added> from = new HashMap<>();
        Set<Added> failed = new HashSet<>();
        Set<String> used = HubContent.ids(kept);
        for (HubElement element : kept) {
            Optional<Added> by = active.stream()
                    .filter(added -> added.extension().replace().containsKey(element.id()))
                    .findFirst();
            if (by.isEmpty()) {
                elements.add(element);
                continue;
            }
            List<HubElement> instead = List.of(by.get().extension().replace().get(element.id()));
            Set<String> others = new HashSet<>(used);
            others.removeAll(HubContent.ids(List.of(element)));
            if (by.get().code().ask("replace", () -> unique(instead, others)).isEmpty()) {
                failed.add(by.get());
                elements.add(element);
                continue;
            }
            elements.addAll(instead);
            HubContent.ids(instead).forEach(id -> from.put(id, by.get()));
            used = others;
        }
        for (Added added : active) {
            Set<String> after = new HashSet<>(used);
            Optional<List<HubElement>> more = failed.contains(added)
                    ? Optional.empty()
                    : added.code()
                            .ask(
                                    "add",
                                    () -> unique(
                                            List.copyOf(added.extension().add().apply(player)), after));
            if (more.isEmpty()) {
                elements.add(HubElement.Empty.of(
                        "error:" + added.extension().id(), added.code().problem()));
                continue;
            }
            elements.addAll(more.get());
            HubContent.ids(more.get()).forEach(id -> from.put(id, added));
            used = after;
        }
        return new HubContent(elements, from);
    }

    private static List<HubElement> unique(List<HubElement> elements, Set<String> used) {
        HubContent.usedTwice(elements, used).ifPresent(id -> {
            throw new DomainException("The element id " + id + " is already used on this page.");
        });
        return elements;
    }

    private Setting<Boolean> define(String modId, HubExtension extension) {
        Result<Setting<Boolean>> result = settings.register(
                SettingDefinition.server(
                                "controlcore",
                                "hub-extension." + extension.id().replace(':', '.') + ".enabled",
                                SettingType.bool(),
                                true)
                        .named(Text.key("controlcore.hub.extension.enabled.name", "Show this addition"))
                        .describedAs(Text.key(
                                        "controlcore.hub.extension.enabled.desc",
                                        "Off takes away what {extension} changes on the page {page}.")
                                .with("extension", extension.id(), "page", extension.pageId()))
                        .inCategory(Text.key("controlcore.hub.extensions", "Additions to hub pages")),
                modNames.of(modId));
        if (result.isFailure()) {
            throw new DomainException(result.error().description());
        }
        return result.value();
    }

    private static String folded(String id) {
        return id.strip().toLowerCase(Locale.ROOT);
    }
}
