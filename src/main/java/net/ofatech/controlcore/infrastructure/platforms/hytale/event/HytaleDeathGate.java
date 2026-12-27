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
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Set;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.domain.ports.game.DeathGate.DeathEvent;
import net.ofatech.controlcore.domain.ports.game.DeathGate.DeathObserver;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleDeathGate implements DeathGate {

    private final ComponentRegistryProxy<EntityStore> entities;
    private final Log log;
    /** Set by the automation worker after construction; never null. */
    private volatile DeathObserver observer = DeathObserver.NONE;

    public HytaleDeathGate(ComponentRegistryProxy<EntityStore> entities, Log log) {
        this.entities = entities;
        this.log = log;
    }

    @Override
    public void observe(DeathObserver watcher) {
        this.observer = watcher;
    }

    @Override
    public void listen(Rules rules) {
        entities.registerSystem(new DeathRuleSystem(rules, log, () -> observer));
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
        private final Supplier<DeathObserver> observer;

        DeathRuleSystem(Rules rules, Log log, Supplier<DeathObserver> observer) {
            this.rules = rules;
            this.log = log;
            this.observer = observer;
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
                String playerName = player.getUsername();
                apply(rules, log, PlayerId.of(player.getUuid()), world, death);
                try {
                    String cause = deathCause(death);
                    String killer = killer(death, store);
                    DeathObserver watcher = observer.get();
                    if (watcher != DeathObserver.NONE) {
                        watcher.onDeath(
                                new DeathEvent(PlayerId.of(player.getUuid()), playerName, world, cause, killer));
                    }
                } catch (RuntimeException e) {
                    log.error("Automation death event for " + player + " could not be queued", e);
                }
            }
        }

        private static String deathCause(DeathComponent death) {
            try {
                var cause = death.getDeathCause();
                return cause == null ? "" : cause.getId();
            } catch (RuntimeException e) {
                return "";
            }
        }

        /** The killer's name when a player dealt the damage, empty for a mob, a fall or unknown. */
        private static String killer(DeathComponent death, Store<EntityStore> store) {
            try {
                var damage = death.getDeathInfo();
                if (damage == null) {
                    return "";
                }
                var source = damage.getSource();
                if (!(source instanceof Damage.EntitySource entity)) {
                    return "";
                }
                var ref = entity.getRef();
                if (ref == null || !ref.isValid()) {
                    return "";
                }
                var killer = store.getComponent(ref, PlayerRef.getComponentType());
                return killer == null ? "" : killer.getUsername();
            } catch (RuntimeException e) {
                return "";
            }
        }
    }
}
