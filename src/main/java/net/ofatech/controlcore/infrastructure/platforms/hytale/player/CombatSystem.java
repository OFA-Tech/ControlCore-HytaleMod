package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.SystemGroup;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.entity.damage.DamageDataComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageEventSystem;
import com.hypixel.hytale.server.core.modules.entity.damage.DamageModule;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Hytale's own last combat action also counts falling and choking, so hits with an attacker are noted here. */
final class CombatSystem extends DamageEventSystem {

    private final CombatTimes times;

    CombatSystem(CombatTimes times) {
        this.times = times;
    }

    // Hytale drops cancelled hits before this group; other mods refuse a hit by setting its damage to zero.
    static Optional<Ref<EntityStore>> attacker(Damage damage, Ref<EntityStore> victim) {
        boolean landed = damage.getAmount() > 0 || damage.getMetaObject(Damage.BLOCKED);
        return landed
                        && damage.getSource() instanceof Damage.EntitySource entity
                        && !entity.getRef().equals(victim)
                ? Optional.of(entity.getRef())
                : Optional.empty();
    }

    @Override
    public void handle(
            int index,
            ArchetypeChunk<EntityStore> chunk,
            Store<EntityStore> store,
            CommandBuffer<EntityStore> commands,
            Damage damage) {
        Ref<EntityStore> victim = chunk.getReferenceTo(index);
        attacker(damage, victim).ifPresent(attacker -> {
            hit(store, victim);
            hit(store, attacker);
        });
    }

    private void hit(Store<EntityStore> store, Ref<EntityStore> entity) {
        PlayerRef player = entity.isValid() ? store.getComponent(entity, PlayerRef.getComponentType()) : null;
        if (player != null) {
            Duration delay = store.getExternalData()
                    .getWorld()
                    .getGameplayConfig()
                    .getCombatConfig()
                    .getOutOfCombatDelay();
            times.hit(PlayerId.of(player.getUuid()), delay, Instant.now());
        }
    }

    @Override
    public Query<EntityStore> getQuery() {
        return DamageDataComponent.getComponentType();
    }

    @Override
    public SystemGroup<EntityStore> getGroup() {
        return DamageModule.get().getInspectDamageGroup();
    }
}
