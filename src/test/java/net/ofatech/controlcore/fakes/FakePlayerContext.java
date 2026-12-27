package net.ofatech.controlcore.fakes;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;

public final class FakePlayerContext implements PlayerContext, PlayerWorlds {

    private final Map<PlayerId, String> worlds = new HashMap<>();
    public int lookups;

    public FakePlayerContext world(PlayerId player, String world) {
        worlds.put(player, world);
        return this;
    }

    @Override
    public Optional<String> of(PlayerId player) {
        lookups++;
        return Optional.ofNullable(worlds.get(player));
    }

    @Override
    public void entered(PlayerId player, String world) {
        worlds.put(player, world);
    }

    @Override
    public void found(PlayerId player, String world) {
        worlds.putIfAbsent(player, world);
    }

    @Override
    public void left(PlayerId player) {
        worlds.remove(player);
    }

    @Override
    public PlayerContext.Context current(PlayerId player) {
        return new PlayerContext.Context(worlds.getOrDefault(player, ""), "", false);
    }
}
