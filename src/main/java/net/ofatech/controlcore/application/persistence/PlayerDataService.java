package net.ofatech.controlcore.application.persistence;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerData;

@AutoService(PlayerDataApi.class)
public final class PlayerDataService implements PlayerDataApi {

    private final PlayerData data;

    public PlayerDataService(PlayerData data) {
        this.data = data;
    }

    @Override
    public Optional<String> get(PlayerId player, String modId, String key) {
        return data.get(Guard.notNull(player, "player"), stored(modId, key));
    }

    @Override
    public void put(PlayerId player, String modId, String key, String value) {
        data.put(Guard.notNull(player, "player"), stored(modId, key), Guard.notNull(value, "value"));
    }

    @Override
    public void remove(PlayerId player, String modId, String key) {
        data.remove(Guard.notNull(player, "player"), stored(modId, key));
    }

    // The "mod:" prefix keeps mods out of ControlCore's own keys, and no ":" in the id keeps them out of each other's.
    private static String stored(String modId, String key) {
        Guard.notBlank(modId, "modId");
        Guard.notBlank(key, "key");
        if (modId.contains(":")) {
            throw new DomainException("A mod id cannot contain ':' (" + modId + ")");
        }
        return "mod:" + modId.strip() + ":" + key.strip();
    }
}
