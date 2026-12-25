package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.GameMode;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.World;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Instant;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;

public final class HytalePlayerContext implements PlayerContext {

    private final Map<PlayerId, String> modes = new ConcurrentHashMap<>();
    private final CombatTimes combat = new CombatTimes();

    public HytalePlayerContext(ComponentRegistryProxy<EntityStore> entities) {
        entities.registerSystem(new CombatSystem(combat));
    }

    @Override
    public Context current(PlayerId player) {
        boolean inCombat = combat.inCombat(player, Instant.now());
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef != null ? playerRef.getReference() : null;
        if (entity == null || !entity.isValid()) {
            modes.remove(player);
            return new Context("", "", inCombat);
        }
        Store<EntityStore> store = entity.getStore();
        World world = store.getExternalData().getWorld();
        // A refused task leaves the last known mode.
        WorldTasks.run(world, () -> {
            try {
                if (entity.isValid()) {
                    modes.put(player, mode(store, entity));
                }
            } catch (RuntimeException ignored) {
            }
        });
        return new Context(world.getName(), modes.getOrDefault(player, ""), inCombat);
    }

    private static String mode(Store<EntityStore> store, Ref<EntityStore> entity) {
        Player component = store.getComponent(entity, Player.getComponentType());
        GameMode mode = component == null ? null : component.getGameMode();
        return mode == null ? "" : mode.name().toLowerCase(Locale.ROOT);
    }
}
