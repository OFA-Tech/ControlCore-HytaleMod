package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.MaterialsApi;
import net.ofatech.controlcore.application.materials.MaterialService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.material.Material;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.domain.model.material.MaterialValue;
import net.ofatech.controlcore.domain.model.material.ValueKind;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(MaterialsApi.class)
public final class MaterialsApiService implements MaterialsApi {

    private final MaterialService materials;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public MaterialsApiService(MaterialService materials, PlayerDirectory directory) {
        this(materials, directory, ApiActor.MOD);
    }

    private MaterialsApiService(MaterialService materials, PlayerDirectory directory, ApiActor actor) {
        this.materials = materials;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public MaterialsApi actingFor(PlayerId player) {
        return new MaterialsApiService(materials, directory, ApiActor.of(player, directory));
    }

    @Override
    public Subscription add(String modId, int priority, Material material) {
        return materials.add(modId, priority, material);
    }

    @Override
    public Subscription addKind(String modId, int priority, ValueKind kind) {
        return materials.addKind(modId, priority, kind);
    }

    @Override
    public Subscription changeValue(String modId, int priority, String materialId, String kindId, MaterialValue value) {
        return materials.changeValue(modId, priority, materialId, kindId, value);
    }

    @Override
    public Subscription addItem(String modId, int priority, String itemId, String materialId, String form) {
        return materials.addItem(modId, priority, itemId, materialId, form);
    }

    @Override
    public Subscription addLiquid(String modId, int priority, String liquidId, String materialId) {
        return materials.addLiquid(modId, priority, liquidId, materialId);
    }

    @Override
    public Optional<MaterialForm> ofItem(String itemId) {
        return materials.ofItem(itemId);
    }

    @Override
    public Optional<String> ofLiquid(String liquidId) {
        return materials.ofLiquid(liquidId);
    }

    @Override
    public List<String> items(String materialId, String form) {
        return materials.items(materialId, form);
    }

    @Override
    public Optional<String> preferredItem(String materialId, String form) {
        return materials.preferredItem(materialId, form);
    }

    @Override
    public Result<Void> setPreferredItem(String materialId, String form, String itemId) {
        return actor.run(() -> materials.setPreferredItem(materialId, form, itemId, actor.who()));
    }

    @Override
    public Result<Void> resetPreferredItem(String materialId, String form) {
        return actor.run(() -> materials.resetPreferredItem(materialId, form, actor.who()));
    }

    @Override
    public List<Material> all() {
        return materials.all();
    }

    @Override
    public Optional<Material> find(String materialId) {
        return materials.find(materialId);
    }

    @Override
    public List<ValueKind> kinds() {
        return materials.kinds();
    }

    @Override
    public Optional<MaterialValue> value(String materialId, String kindId) {
        return materials.value(materialId, kindId);
    }

    @Override
    public Result<Void> setValue(String materialId, String kindId, double number) {
        return actor.run(() -> materials.setValue(materialId, kindId, number, actor.who()));
    }

    @Override
    public Result<Void> resetValue(String materialId, String kindId) {
        return actor.run(() -> materials.resetValue(materialId, kindId, actor.who()));
    }
}
