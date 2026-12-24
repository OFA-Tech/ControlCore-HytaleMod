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
