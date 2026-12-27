package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;

/** Kept apart from {@link SessionService} so that settings can read it without depending on sessions. */
@AutoService(PlayerWorlds.class)
public final class CurrentWorlds implements PlayerWorlds {

    private final Map<PlayerId, String> worlds = new ConcurrentHashMap<>();

    @Override
    public Optional<String> of(PlayerId player) {
        return Optional.ofNullable(worlds.get(player));
    }

    @Override
    public void entered(PlayerId player, String world) {
        if (world != null && !world.isBlank()) {
            worlds.put(player, world);
        }
    }

    @Override
    public void found(PlayerId player, String world) {
        if (world != null && !world.isBlank()) {
            worlds.putIfAbsent(player, world);
        }
    }

    @Override
    public void left(PlayerId player) {
        worlds.remove(player);
    }
}
