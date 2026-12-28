package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.component.ArchetypeChunk;
import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.tick.EntityTickingSystem;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.entity.InteractionContext;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.modules.interaction.Interactions;
import com.hypixel.hytale.server.core.modules.interaction.components.CarriedBlock;
import com.hypixel.hytale.server.core.modules.interaction.interaction.UnarmedInteractions;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;

/**
 * Items copy the unarmed interactions when they load, before ControlCore changes them, and Hytale 0.8 resolves
 * abilities 2 and 3 only from the rune slots. This gives every key the held item doesn't answer the do-nothing report
 * interaction for as long as that is the case.
 */
final class HeldItemKeySystem extends EntityTickingSystem<EntityStore> {

    static final Set<InteractionType> KEYS = EnumSet.of(
            InteractionType.Secondary,
            InteractionType.Ability1,
            InteractionType.Ability2,
            InteractionType.Ability3,
            InteractionType.Ability4,
            InteractionType.Dodge);

    private final BooleanSupplier on;
    private final BiPredicate<PlayerId, KeySignal> charges;

    HeldItemKeySystem(BooleanSupplier on, BiPredicate<PlayerId, KeySignal> charges) {
        this.on = on;
        this.charges = charges;
    }

    @Override
    public Query<EntityStore> getQuery() {
        return PlayerRef.getComponentType();
    }

    @Override
    public boolean isParallel(int archetypeChunkSize, int taskCount) {
        return false;
    }

    @Override
    public void tick(
            float dt,
            int index,
            ArchetypeChunk<EntityStore> chunk,
            Store<EntityStore> store,
            CommandBuffer<EntityStore> commands) {
        Ref<EntityStore> ref = chunk.getReferenceTo(index);
        Interactions current = chunk.getComponent(index, Interactions.getComponentType());
        PlayerRef player = chunk.getComponent(index, PlayerRef.getComponentType());
        Map<InteractionType, String> wanted = wanted(ref, store, PlayerId.of(player.getUuid()));
        if (KEYS.stream().noneMatch(key -> differs(current, key, wanted.get(key)))) {
            return;
        }
        commands.run(later -> {
            if (ref.isValid()) {
                apply(ref, later, wanted);
            }
        });
    }

    private static void apply(Ref<EntityStore> ref, Store<EntityStore> store, Map<InteractionType, String> wanted) {
        Interactions interactions = store.getComponent(ref, Interactions.getComponentType());
        boolean added = interactions == null;
        if (added) {
            interactions = new Interactions();
        }
        for (InteractionType key : KEYS) {
            update(interactions, key, wanted.get(key));
        }
        if (interactions.isEmpty()) {
            store.tryRemoveComponent(ref, Interactions.getComponentType());
        } else if (added) {
            store.putComponent(ref, Interactions.getComponentType(), interactions);
        }
    }

    /** Whether our interaction must be added, changed or taken away; other mods' and the game's own stay. */
    static boolean differs(Interactions interactions, InteractionType type, String wanted) {
        String id = interactions == null ? null : interactions.getInteractionId(type);
        boolean ours = HytaleEmptyHandInput.REPORT.equals(id) || HytaleEmptyHandInput.CHARGE.equals(id);
        if (wanted == null || (interactions != null && interactions.isOverrideAll())) {
            return ours;
        }
        return id == null || (ours && !id.equals(wanted));
    }

    static void update(Interactions interactions, InteractionType type, String wanted) {
        if (!differs(interactions, type, wanted)) {
            return;
        }
        if (wanted == null || interactions.isOverrideAll()) {
            interactions.removeInteractionId(type);
        } else {
            interactions.setInteractionId(type, wanted);
        }
    }

    /**
     * The override a key needs, or {@code null} for none. An empty hand is answered by the unarmed map, which ends at
     * once, so a charging key needs an override there too, but only where that map holds our own action.
     */
    static String override(boolean unanswered, boolean emptyHandIsOurs, boolean charging) {
        if (charging && (unanswered || emptyHandIsOurs)) {
            return HytaleEmptyHandInput.CHARGE;
        }
        return unanswered ? HytaleEmptyHandInput.REPORT : null;
    }

    private Map<InteractionType, String> wanted(Ref<EntityStore> ref, Store<EntityStore> store, PlayerId player) {
        Map<InteractionType, String> wanted = new EnumMap<>(InteractionType.class);
        InventoryComponent.Tool tool = store.getComponent(ref, InventoryComponent.Tool.getComponentType());
        if (!on.getAsBoolean()
                || store.getComponent(ref, CarriedBlock.getComponentType()) != null
                || (tool != null && tool.isUsingToolsItem())) {
            return wanted;
        }
        for (InteractionType key : KEYS) {
            InteractionContext context = InteractionContext.forInteraction(null, ref, key, store);
            Item item = context.getOriginalItemType();
            boolean rune = context.getHeldItemSectionId() == InventoryComponent.ABILITIES_SECTION_ID;
            KeySignal signal = ability(key);
            String id = override(
                    unanswered(key, rune, item != null, item == null ? Map.of() : item.getInteractions()),
                    !rune && item == null && unarmedIsOurs(key),
                    signal != null && charges.test(player, signal));
            if (id != null) {
                wanted.put(key, id);
            }
        }
        return wanted;
    }

    private static KeySignal ability(InteractionType key) {
        return switch (key) {
            case Ability1 -> KeySignal.ABILITY_1;
            case Ability2 -> KeySignal.ABILITY_2;
            case Ability3 -> KeySignal.ABILITY_3;
            case Ability4 -> KeySignal.ABILITY_4;
            default -> null;
        };
    }

    private static boolean unarmedIsOurs(InteractionType key) {
        UnarmedInteractions empty = UnarmedInteractions.getAssetMap().getAsset(UnarmedInteractions.DEFAULT_UNARMED_ID);
        return empty != null
                && HytaleEmptyHandInput.REPORT.equals(empty.getInteractions().get(key));
    }
    /** {@code present} is false for an empty hand, which the unarmed interactions answer, or an unusable rune. */
    static boolean unanswered(
            InteractionType key, boolean rune, boolean present, Map<InteractionType, String> interactions) {
        return rune ? !present : present && !interactions.containsKey(key);
    }
}
