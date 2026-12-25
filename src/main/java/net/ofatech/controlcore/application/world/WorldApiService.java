package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.domain.model.PlayerId;

@AutoService(WorldApi.class)
public final class WorldApiService implements WorldApi {

    private final WarpsApi warps;
    private final SpawnApi spawn;

    public WorldApiService(WarpsApi warps, SpawnApi spawn) {
        this.warps = warps;
        this.spawn = spawn;
    }

    @Override
    public WorldApi actingFor(PlayerId player) {
        return new WorldApiService(warps.actingFor(player), spawn.actingFor(player));
    }

    @Override
    public WarpsApi warps() {
        return warps;
    }

    @Override
    public SpawnApi spawn() {
        return spawn;
    }
}
