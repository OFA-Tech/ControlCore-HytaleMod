package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.OrderPriority;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.server.core.asset.type.gameplay.DeathConfig.ItemsLossMode;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleDeathGate implements DeathGate {

    private final ComponentRegistryProxy<EntityStore> entities;
    private final Log log;

    public HytaleDeathGate(ComponentRegistryProxy<EntityStore> entities, Log log) {
        this.entities = entities;
        this.log = log;
    }

    @Override
    public void listen(Rules rules) {
        entities.registerSystem(new DeathRuleSystem(rules, log));
    }

    static void apply(Rules rules, Log log, PlayerId player, String world, DeathComponent death) {
        try {
            DeathRule rule = rules.outcome(player, world, death.getItemsLossMode() == ItemsLossMode.NONE)
                    .rule();
            switch (rule.choice()) {
                case DEFAULT -> {}
                case KEEP -> set(death, ItemsLossMode.NONE, 0, 0);
                case DROP -> death.setItemsLossMode(ItemsLossMode.ALL);
                case CUSTOM -> set(death, ItemsLossMode.CONFIGURED, rule.items(), rule.wear());
            }
        } catch (RuntimeException e) {
            log.error("Could not apply the death rule of " + player + "; the game's own penalty applies", e);
        }
    }

    private static void set(DeathComponent death, ItemsLossMode mode, int items, int wear) {
        death.setItemsLossMode(mode);
        death.setItemsAmountLossPercentage(items);
        death.setItemsDurabilityLossPercentage(wear);
    }

    static final class DeathRuleSystem extends DeathSystems.OnDeathSystem {

        // CLOSEST: other mods' death systems that also run after the config must read our values.
        private static final Set<Dependency<EntityStore>> DEPENDENCIES = Set.of(
                new SystemDependency<>(Order.AFTER, DeathSystems.PlayerDropItemsConfig.class, OrderPriority.CLOSEST),
                new SystemDependency<>(Order.BEFORE, DeathSystems.DropPlayerDeathItems.class));

        private final Rules rules;
        private final Log log;

        DeathRuleSystem(Rules rules, Log log) {
            this.rules = rules;
            this.log = log;
        }

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return DEPENDENCIES;
        }

        @Override
        public Query<EntityStore> getQuery() {
            return PlayerRef.getComponentType();
        }

        @Override
        public void onComponentAdded(
                Ref<EntityStore> ref,
                DeathComponent death,
                Store<EntityStore> store,
                CommandBuffer<EntityStore> commands) {
            PlayerRef player = store.getComponent(ref, PlayerRef.getComponentType());
            if (player != null) {
                String world = store.getExternalData().getWorld().getName();
                apply(rules, log, PlayerId.of(player.getUuid()), world, death);
            }
        }
    }
}
