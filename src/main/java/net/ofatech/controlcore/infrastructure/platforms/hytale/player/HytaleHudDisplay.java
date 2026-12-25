package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.HudComponent;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.ports.game.HudDisplay;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.infrastructure.platforms.hytale.WorldTasks;

public final class HytaleHudDisplay implements HudDisplay {

    private static final Map<HudPart, HudComponent> COMPONENTS = new EnumMap<>(HudPart.class);

    private final Log log;

    public HytaleHudDisplay(Log log) {
        this.log = log;
    }

    static {
        for (HudPart part : HudPart.values()) {
            COMPONENTS.put(part, HudComponent.valueOf(pascalCase(part.name())));
        }
    }

    @Override
    public CompletableFuture<Boolean> update(PlayerId player, Set<HudPart> hide, Set<HudPart> show) {
        PlayerRef playerRef = Universe.get().getPlayer(player.value());
        Ref<EntityStore> entity = playerRef != null ? playerRef.getReference() : null;
        if (entity == null || !entity.isValid()) {
            return CompletableFuture.completedFuture(false);
        }
        Store<EntityStore> store = entity.getStore();
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        Runnable task = () -> {
            try {
                Player component = entity.isValid() ? store.getComponent(entity, Player.getComponentType()) : null;
                if (component == null) {
                    done.complete(false);
                    return;
                }
                if (!show.isEmpty()) {
                    component.getHudManager().showHudComponents(playerRef, components(show));
                }
                if (!hide.isEmpty()) {
                    component.getHudManager().hideHudComponents(playerRef, components(hide));
                }
                done.complete(true);
            } catch (Throwable e) {
                Failures.throwIfFatal(e);
                done.completeExceptionally(e);
            }
        };
        if (!WorldTasks.run(store.getExternalData().getWorld(), task, () -> done.complete(false), log)) {
            done.complete(false);
        }
        return done;
    }

    private static HudComponent[] components(Set<HudPart> parts) {
        return parts.stream().map(COMPONENTS::get).toArray(HudComponent[]::new);
    }

    private static String pascalCase(String constant) {
        StringBuilder name = new StringBuilder();
        for (String word : constant.split("_")) {
            name.append(word.charAt(0)).append(word.substring(1).toLowerCase(Locale.ROOT));
        }
        return name.toString();
    }
}
