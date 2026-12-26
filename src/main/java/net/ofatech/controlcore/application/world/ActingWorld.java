package net.ofatech.controlcore.application.world;

import net.ofatech.controlcore.api.SpawnApi;
import net.ofatech.controlcore.api.TimeApi;
import net.ofatech.controlcore.api.WarpsApi;
import net.ofatech.controlcore.api.WeatherApi;
import net.ofatech.controlcore.api.WorldApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/** The world sections with one player's rights. */
record ActingWorld(WorldApi root, WarpsApi warps, SpawnApi spawn, TimeApi time, WeatherApi weather, Acting who)
        implements WorldApi {

    @Override
    public WorldApi actingFor(PlayerId player) {
        return root.actingFor(player);
    }

    @Override
    public Subscription keepsTime(String modId, String world) {
        return who.admin() ? root.keepsTime(modId, world) : () -> {};
    }
}
