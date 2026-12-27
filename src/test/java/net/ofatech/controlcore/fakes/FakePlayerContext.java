package net.ofatech.controlcore.fakes;

import java.util.HashMap;
import java.util.Map;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;

public final class FakePlayerContext implements PlayerContext {

    private final Map<PlayerId, String> worlds = new HashMap<>();

    public FakePlayerContext world(PlayerId player, String world) {
        worlds.put(player, world);
        return this;
    }

    @Override
    public PlayerContext.Context current(PlayerId player) {
        return new PlayerContext.Context(worlds.getOrDefault(player, ""), "", false);
    }
}
