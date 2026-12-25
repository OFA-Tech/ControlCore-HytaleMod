package net.ofatech.controlcore.application.world;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.domain.model.PlayerId;

@AutoService(WorldApi.class)
public final class WorldApiService implements WorldApi {

    private final WarpsApi warps;

    public WorldApiService(WarpsApi warps) {
        this.warps = warps;
    }

    @Override
    public WorldApi actingFor(PlayerId player) {
        return new WorldApiService(warps.actingFor(player));
    }

    @Override
    public WarpsApi warps() {
        return warps;
    }
}
