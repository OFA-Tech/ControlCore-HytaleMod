package net.ofatech.controlcore.application.materials;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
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
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.MaterialValue.Basis;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.MaterialFile;
import net.ofatech.controlcore.domain.ports.config.MaterialFile.Changes;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** The shared materials. Events are sent outside the lock, because a listener may change them again. */
public final class MaterialService {

    // Ids cannot hold it, so it can join two of them.
    private static final String SEPARATOR = "/";

    private final AddonTable<Material> materials;
    private final AddonTable<ValueKind> kinds;
    private final AddonTable<MaterialValue> changes;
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
        this.saves = saves;
        this.file = file;
        this.policy = policy;
        this.history = history;
        this.publisher = publisher;
        this.log = log;
        BuiltInMaterials.kinds().forEach(kind -> kinds.put("controlcore", kind.id(), 0, kind));
        BuiltInMaterials.materials().forEach(material -> materials.put("controlcore", material.id(), 0, material));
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
            return Result.failure(Error.notFound(
                    "Materials.Unknown",
                    Text.key("controlcore.errors.materials.unknown", "There is no material {id}.")
                            .with("id", materialId)));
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
        return change(material.get().id(), kind.get().id(), Optional.of(number));
    }

    public Result<Void> resetValue(String materialId, String kindId, Optional<PlayerId> who) {
        if (!mayChange(who)) {
            return Result.failure(forbidden());
        }
        Optional<String> material = id(materialId);
        Optional<String> kind = id(kindId);
        return material.isEmpty() || kind.isEmpty()
                ? Result.success()
                : change(material.get(), kind.get(), Optional.empty());
    }

    private Result<Void> change(String material, String kind, Optional<Double> number) {
        return HeldChanges.during(() -> changeNow(material, kind, number));
    }

    private Result<Void> changeNow(String material, String kind, Optional<Double> number) {
        synchronized (this) {
            Map<String, Map<String, Double>> next = new TreeMap<>();
            server().values().forEach((id, values) -> next.put(id, new TreeMap<>(values)));
            if (unreadable) {
                return Result.failure(Error.unavailable(
                        "Materials.Unreadable",
                        Text.key(
                                        "controlcore.errors.materials.unreadable",
                                        "{file} has a mistake in it, so materials can't be changed. Fix or delete it and restart.")
                                .with("file", file.path().getFileName().toString())));
            }
            Map<String, Double> values = next.computeIfAbsent(material, key -> new TreeMap<>());
            Optional<Double> before =
                    Optional.ofNullable(number.isPresent() ? values.put(kind, number.get()) : values.remove(kind));
            if (before.equals(number)) {
                return Result.success();
            }
            if (values.isEmpty()) {
                next.remove(material);
            }
            Changes changed = new Changes(next);
            Result<Void> saved = save().write(file.write(changed));
            if (saved.isFailure()) {
                return saved;
            }
            server = changed;
            history.record(Kind.MATERIAL, target(material, kind), text(before), text(number), false);
        }
        publisher.publish(new MaterialChanged(material));
        return Result.success();
    }

    /** Undoes one entry of History. */
    public Result<Void> rollback(String target, String before, Optional<PlayerId> who) {
        String[] ids = target.split(SEPARATOR);
        return before.isEmpty()
                ? resetValue(ids[0], ids[1], who)
                : setValue(ids[0], ids[1], Double.parseDouble(before), who);
    }

    public String what(String target, Translator tr) {
        String[] ids = target.split(SEPARATOR);
        return tr.t(
                "controlcore.history.what.material",
                "material",
                materials.find(ids[0]).map(found -> tr.translate(found.name())).orElse(ids[0]),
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

    private boolean mayChange(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    private Changes server() {
        Changes now = server;
        return now != null ? now : load();
    }

    private synchronized Changes load() {
        if (server == null) {
            try {
                server = save().read().map(file::read).orElse(new Changes(Map.of()));
            } catch (RuntimeException e) {
                log.error("Could not understand " + file.path() + ", so this server's own material values are off", e);
                unreadable = true;
                server = new Changes(Map.of());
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

    private static String text(Optional<Double> number) {
        return number.map(String::valueOf).orElse("");
    }

    private static Error forbidden() {
        return Error.forbidden(
                "Materials.Forbidden",
                Text.key("controlcore.errors.materials.forbidden", "Only admins can change materials."));
    }
}
