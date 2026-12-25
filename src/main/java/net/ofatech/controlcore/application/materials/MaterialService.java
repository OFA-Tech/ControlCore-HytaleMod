package net.ofatech.controlcore.application.materials;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.event.MaterialChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.MaterialFile;
import net.ofatech.controlcore.domain.ports.config.MaterialFile.Changes;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.GameItems;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** The shared materials. Events are sent outside the lock, because a listener may change them again. */
public final class MaterialService {

    // Ids cannot hold it, so it can join two of them.
    private static final String SEPARATOR = "/";
    private static final String OURS = "controlcore";

    /** The tables fold ids, so an item or liquid id is kept as it was written. */
    private record ItemLink(String itemId, String modId, MaterialForm of) {}

    private record LiquidLink(String liquidId, String materialId) {}

    private final AddonTable<Material> materials;
    private final AddonTable<ValueKind> kinds;
    private final AddonTable<MaterialValue> changes;
    private final AddonTable<ItemLink> items;
    private final AddonTable<LiquidLink> liquids;
    private final SavesService saves;
    private final MaterialFile file;
    private final SettingPermissionPolicy policy;
    private final ChangeRecorder history;
    private final EventPublisher publisher;
    private final Log log;

    // Never changed in place, so machines can read it without the lock.
    private volatile Changes server;
    private boolean unreadable;

    public MaterialService(
            ClashesService clashes,
            SavesService saves,
            MaterialFile file,
            GameItems game,
            SettingPermissionPolicy policy,
            ChangeRecorder history,
            EventPublisher publisher,
            Log log) {
        this.materials = clashes.table("controlcore:materials", Text.key("controlcore.materials.table", "Materials"));
        this.kinds = clashes.table(
                "controlcore:material-kinds",
                Text.key("controlcore.materials.table_kinds", "Kinds of material values"));
        this.changes = clashes.table(
                "controlcore:material-values",
                Text.key("controlcore.materials.table_values", "Changed material values"));
        this.items = clashes.table(
                "controlcore:material-items",
                Text.key("controlcore.materials.table_items", "Items and their materials"));
        this.liquids = clashes.table(
                "controlcore:material-liquids",
                Text.key("controlcore.materials.table_liquids", "Liquids and their materials"));
        this.saves = saves;
        this.file = file;
        this.policy = policy;
        this.history = history;
        this.publisher = publisher;
        this.log = log;
        BuiltInMaterials.kinds().forEach(kind -> kinds.put(OURS, kind.id(), 0, kind));
        BuiltInMaterials.materials().forEach(material -> materials.put(OURS, material.id(), 0, material));
        game.items().forEach((item, of) -> items.put(OURS, item, 0, new ItemLink(item, OURS, of)));
        game.liquids().forEach((liquid, material) -> liquids.put(OURS, liquid, 0, new LiquidLink(liquid, material)));
        game.markWith(this::ofItem);
    }

    public Subscription add(String modId, int priority, Material material) {
        Guard.notNull(material, "material");
        return announced(material.id(), materials.put(modId, material.id(), priority, material));
    }

    public Subscription addKind(String modId, int priority, ValueKind kind) {
        return kinds.put(modId, Guard.notNull(kind, "kind").id(), priority, kind);
    }

    public Subscription changeValue(String modId, int priority, String materialId, String kindId, MaterialValue value) {
        String material = SettingId.of(materialId).toString();
        return announced(
                material,
                changes.put(modId, target(material, SettingId.of(kindId).toString()), priority, value));
    }

    private Subscription announced(String materialId, Subscription added) {
        publisher.publish(new MaterialChanged(materialId));
        return () -> {
            added.close();
            publisher.publish(new MaterialChanged(materialId));
        };
    }

    public Subscription addItem(String modId, int priority, String itemId, String materialId, String form) {
        MaterialForm of = new MaterialForm(materialId, form);
        String item = Guard.notBlank(itemId, "itemId").strip();
        String mod = Guard.notBlank(modId, "modId").strip().toLowerCase(Locale.ROOT);
        return linked(
                () -> ofItem(item).map(MaterialForm::materialId),
                () -> items.put(mod, item, priority, new ItemLink(item, mod, of)));
    }

    public Subscription addLiquid(String modId, int priority, String liquidId, String materialId) {
        String material = SettingId.of(materialId).toString();
        String liquid = Guard.notBlank(liquidId, "liquidId").strip();
        return linked(
                () -> ofLiquid(liquid), () -> liquids.put(modId, liquid, priority, new LiquidLink(liquid, material)));
    }

    /** Taking an item or a liquid over changes two materials: the one that loses it and the one that gets it. */
    private Subscription linked(Supplier<Optional<String>> material, Supplier<Subscription> link) {
        Optional<String> before = material.get();
        Subscription added = link.get();
        announce(before, material.get());
        return () -> {
            Optional<String> until = material.get();
            added.close();
            announce(until, material.get());
        };
    }

    private void announce(Optional<String> before, Optional<String> now) {
        Stream.concat(before.stream(), now.stream())
                .distinct()
                .forEach(material -> publisher.publish(new MaterialChanged(material)));
    }

    public Optional<MaterialForm> ofItem(String itemId) {
        return items.find(itemId).map(ItemLink::of);
    }

    public Optional<String> ofLiquid(String liquidId) {
        return liquids.find(liquidId).map(LiquidLink::materialId);
    }

    /** The game's own items first, then by mod id: the order in which machines choose one. */
    public List<String> items(String materialId, String form) {
        return form(materialId, form).stream()
                .flatMap(wanted ->
                        items.all().values().stream().filter(link -> link.of().equals(wanted)))
                .sorted(Comparator.comparing((ItemLink link) -> !link.modId().equals(OURS))
                        .thenComparing(ItemLink::modId)
                        .thenComparing(ItemLink::itemId))
                .map(ItemLink::itemId)
                .toList();
    }

    public List<String> forms(String materialId) {
        return items.all().values().stream()
                .filter(link -> link.of().materialId().equals(materialId))
                .map(link -> link.of().form())
                .distinct()
                .sorted()
                .toList();
    }

    public List<String> liquids(String materialId) {
        return liquids.all().values().stream()
                .filter(link -> link.materialId().equals(materialId))
                .map(LiquidLink::liquidId)
                .toList();
    }

    /** What an admin chose, also while that item is not linked. */
    public Optional<String> chosenItem(String materialId, String form) {
        return form(materialId, form)
                .map(of ->
                        server().items().getOrDefault(of.materialId(), Map.of()).get(of.form()));
    }

    public Optional<String> preferredItem(String materialId, String form) {
        List<String> all = items(materialId, form);
        return chosenItem(materialId, form)
                .filter(all::contains)
                .or(() -> all.stream().findFirst());
    }

    private static Optional<MaterialForm> form(String materialId, String form) {
        try {
            return Optional.of(new MaterialForm(materialId, form));
        } catch (DomainException e) {
            return Optional.empty();
        }
    }

    public List<Material> all() {
        Map<String, Map<String, MaterialValue>> changed = new HashMap<>();
        changes.all().forEach((target, value) -> {
            String[] ids = target.split(SEPARATOR);
            changed.computeIfAbsent(ids[0], key -> new HashMap<>()).put(ids[1], value);
        });
        return materials.all().values().stream()
                .map(material -> withChanges(material, changed.getOrDefault(material.id(), Map.of())))
                .toList();
    }

    public Optional<Material> find(String materialId) {
        return id(materialId).flatMap(materials::find).map(material -> {
            Map<String, MaterialValue> changed = new HashMap<>();
            changes.all().forEach((target, value) -> {
                String[] ids = target.split(SEPARATOR);
                if (ids[0].equals(material.id())) {
                    changed.put(ids[1], value);
                }
            });
            return withChanges(material, changed);
        });
    }

    private Material withChanges(Material material, Map<String, MaterialValue> changed) {
        Map<String, MaterialValue> values = new HashMap<>(material.values());
        values.putAll(changed);
        server().values()
                .getOrDefault(material.id(), Map.of())
                .forEach((kind, number) -> values.put(kind, set(number)));
        return new Material(
                material.id(), material.name(), material.type(), material.element(), material.madeOf(), values);
    }

    public List<ValueKind> kinds() {
        return List.copyOf(kinds.all().values());
    }

    public Optional<MaterialValue> value(String materialId, String kindId) {
        Optional<Material> material = id(materialId).flatMap(materials::find);
        Optional<String> kind = id(kindId);
        if (material.isEmpty() || kind.isEmpty()) {
            return Optional.empty();
        }
        String id = material.get().id();
        return Optional.ofNullable(server().values().getOrDefault(id, Map.of()).get(kind.get()))
                .map(MaterialService::set)
                .or(() -> changes.find(target(id, kind.get())))
                .or(() -> Optional.ofNullable(material.get().values().get(kind.get())));
    }

    public Result<Void> setValue(String materialId, String kindId, double number, Optional<PlayerId> who) {
        Optional<Material> material = id(materialId).flatMap(materials::find);
        Optional<ValueKind> kind = id(kindId).flatMap(kinds::find);
        if (!mayChange(who)) {
            return Result.failure(forbidden());
        }
        if (material.isEmpty()) {
            return unknown(materialId);
        }
        if (kind.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Materials.UnknownKind",
                    Text.key("controlcore.errors.materials.unknown_kind", "There is no kind of value {id}.")
                            .with("id", kindId)));
        }
        if (!MaterialValue.valid(number)) {
            return Result.failure(Error.validation(
                    "Materials.BadNumber",
                    Text.key("controlcore.errors.materials.bad_number", "Write a number above 0.")));
        }
        return changeValue(material.get().id(), kind.get().id(), Optional.of(number));
    }

    public Result<Void> resetValue(String materialId, String kindId, Optional<PlayerId> who) {
        if (!mayChange(who)) {
            return Result.failure(forbidden());
        }
        Optional<String> material = id(materialId);
        Optional<String> kind = id(kindId);
        return material.isEmpty() || kind.isEmpty()
                ? Result.success()
                : changeValue(material.get(), kind.get(), Optional.empty());
    }

    public Result<Void> setPreferredItem(String materialId, String form, String itemId, Optional<PlayerId> who) {
        if (!mayChange(who)) {
            return Result.failure(forbidden());
        }
        Optional<String> item = items(materialId, form).stream()
                .filter(one -> one.equalsIgnoreCase(itemId.strip()))
                .findFirst();
        if (item.isEmpty()) {
            return Result.failure(Error.validation(
                    "Materials.NotThatItem",
                    Text.key(
                                    "controlcore.errors.materials.not_that_item",
                                    "{item} isn't linked to {material} as {form}.")
                            .with("item", itemId)
                            .with("material", materialId)
                            .with("form", form)));
        }
        return changeItem(new MaterialForm(materialId, form), item);
    }

    public Result<Void> resetPreferredItem(String materialId, String form, Optional<PlayerId> who) {
        if (!mayChange(who)) {
            return Result.failure(forbidden());
        }
        return form(materialId, form)
                .map(of -> changeItem(of, Optional.empty()))
                .orElseGet(Result::success);
    }

    private Result<Void> changeValue(String material, String kind, Optional<Double> number) {
        return change(material, kind, number, Changes::values, (now, values) -> new Changes(values, now.items()));
    }

    private Result<Void> changeItem(MaterialForm of, Optional<String> item) {
        return change(
                of.materialId(), of.form(), item, Changes::items, (now, items) -> new Changes(now.values(), items));
    }

    private <V> Result<Void> change(
            String material,
            String key,
            Optional<V> to,
            Function<Changes, Map<String, Map<String, V>>> part,
            BiFunction<Changes, Map<String, Map<String, V>>, Changes> with) {
        return HeldChanges.during(() -> changeNow(material, key, to, part, with));
    }

    private <V> Result<Void> changeNow(
            String material,
            String key,
            Optional<V> to,
            Function<Changes, Map<String, Map<String, V>>> part,
            BiFunction<Changes, Map<String, Map<String, V>>, Changes> with) {
        synchronized (this) {
            Changes now = server();
            Map<String, Map<String, V>> next = new TreeMap<>();
            part.apply(now).forEach((id, kept) -> next.put(id, new TreeMap<>(kept)));
            if (unreadable) {
                return Result.failure(Error.unavailable(
                        "Materials.Unreadable",
                        Text.key(
                                        "controlcore.errors.materials.unreadable",
                                        "{file} has a mistake in it, so materials can't be changed. Fix or delete it and restart.")
                                .with("file", file.path().getFileName().toString())));
            }
            Map<String, V> mine = next.computeIfAbsent(material, id -> new TreeMap<>());
            Optional<V> before = Optional.ofNullable(to.isPresent() ? mine.put(key, to.get()) : mine.remove(key));
            if (before.equals(to)) {
                return Result.success();
            }
            if (mine.isEmpty()) {
                next.remove(material);
            }
            Changes changed = with.apply(now, next);
            Result<Void> saved = save().write(file.write(changed));
            if (saved.isFailure()) {
                return saved;
            }
            server = changed;
            history.record(Kind.MATERIAL, target(material, key), text(before), text(to), false);
        }
        publisher.publish(new MaterialChanged(material));
        return Result.success();
    }

    /** Undoes one entry of History. */
    public Result<Void> rollback(String target, String before, Optional<PlayerId> who) {
        String[] ids = target.split(SEPARATOR);
        if (isForm(ids[1])) {
            return before.isEmpty()
                    ? resetPreferredItem(ids[0], ids[1], who)
                    : setPreferredItem(ids[0], ids[1], before, who);
        }
        return before.isEmpty()
                ? resetValue(ids[0], ids[1], who)
                : setValue(ids[0], ids[1], Double.parseDouble(before), who);
    }

    public String what(String target, Translator tr) {
        String[] ids = target.split(SEPARATOR);
        String material =
                materials.find(ids[0]).map(found -> tr.translate(found.name())).orElse(ids[0]);
        if (isForm(ids[1])) {
            return tr.t("controlcore.history.what.material_item", "material", material, "form", ids[1]);
        }
        return tr.t(
                "controlcore.history.what.material",
                "material",
                material,
                "kind",
                kinds.find(ids[1]).map(found -> tr.translate(found.name())).orElse(ids[1]));
    }

    public String shown(String target, String value, Translator tr) {
        if (value.isEmpty()) {
            return tr.t("controlcore.history.value.material_default");
        }
        String kind = target.substring(target.indexOf(SEPARATOR) + 1);
        return (value + " " + kinds.find(kind).map(ValueKind::unit).orElse("")).strip();
    }

    /** Kinds of value are {@code modId:name}; a form cannot hold a colon. */
    private static boolean isForm(String key) {
        return key.indexOf(':') < 0;
    }

    public boolean mayChange(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    private Changes server() {
        Changes now = server;
        return now != null ? now : load();
    }

    private synchronized Changes load() {
        if (server == null) {
            try {
                server = save().read().map(file::read).orElse(Changes.NONE);
            } catch (RuntimeException e) {
                log.error(
                        "Could not understand " + file.path() + ", so this server's own changes to materials are off ("
                                + e.getClass().getSimpleName() + ")",
                        null);
                unreadable = true;
                server = Changes.NONE;
            }
        }
        return server;
    }

    private Save save() {
        return saves.file("controlcore", file.path(), SaveFormat.version(1));
    }

    private static MaterialValue set(double number) {
        return MaterialValue.of(number, "").withBasis(Basis.SERVER);
    }

    private static Optional<String> id(String text) {
        Result<SettingId> parsed = SettingId.parse(text);
        return parsed.isFailure()
                ? Optional.empty()
                : Optional.of(parsed.value().toString());
    }

    private static String target(String material, String kind) {
        return material + SEPARATOR + kind;
    }

    private static String text(Optional<?> value) {
        return value.map(Object::toString).orElse("");
    }

    static <T> Result<T> unknown(String materialId) {
        return Result.failure(Error.notFound(
                "Materials.Unknown",
                Text.key("controlcore.errors.materials.unknown", "There is no material {id}.")
                        .with("id", materialId)));
    }

    private static Error forbidden() {
        return Error.forbidden(
                "Materials.Forbidden",
                Text.key("controlcore.errors.materials.forbidden", "Only admins can change materials."));
    }
}
