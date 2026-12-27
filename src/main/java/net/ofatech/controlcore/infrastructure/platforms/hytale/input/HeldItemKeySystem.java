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
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;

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

    HeldItemKeySystem(BooleanSupplier on) {
        this.on = on;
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
        Set<InteractionType> unanswered = unanswered(ref, store);
        if (KEYS.stream().noneMatch(key -> differs(current, key, unanswered.contains(key)))) {
            return;
        }
        commands.run(later -> {
            if (ref.isValid()) {
                apply(ref, later, unanswered);
            }
        });
    }

    private static void apply(Ref<EntityStore> ref, Store<EntityStore> store, Set<InteractionType> unanswered) {
        Interactions interactions = store.getComponent(ref, Interactions.getComponentType());
        boolean added = interactions == null;
        if (added) {
            interactions = new Interactions();
        }
        for (InteractionType key : KEYS) {
            update(interactions, key, unanswered.contains(key));
        }
        if (interactions.isEmpty()) {
            store.tryRemoveComponent(ref, Interactions.getComponentType());
        } else if (added) {
            store.putComponent(ref, Interactions.getComponentType(), interactions);
        }
    }

    /** Whether the report interaction must be added or taken away; other mods' and the game's own overrides stay. */
    static boolean differs(Interactions interactions, InteractionType type, boolean wanted) {
        String id = interactions == null ? null : interactions.getInteractionId(type);
        boolean ours = HytaleEmptyHandInput.interactionId(type).equals(id);
        boolean blocked = interactions != null && interactions.isOverrideAll();
        return wanted && !blocked ? id == null : ours;
    }

    static void update(Interactions interactions, InteractionType type, boolean wanted) {
        if (!differs(interactions, type, wanted)) {
            return;
        }
        if (interactions.getInteractionId(type) == null) {
            interactions.setInteractionId(type, HytaleEmptyHandInput.interactionId(type));
        } else {
            interactions.removeInteractionId(type);
        }
    }

    private Set<InteractionType> unanswered(Ref<EntityStore> ref, Store<EntityStore> store) {
        Set<InteractionType> keys = EnumSet.noneOf(InteractionType.class);
        InventoryComponent.Tool tool = store.getComponent(ref, InventoryComponent.Tool.getComponentType());
        if (!on.getAsBoolean()
                || store.getComponent(ref, CarriedBlock.getComponentType()) != null
                || (tool != null && tool.isUsingToolsItem())) {
            return keys;
        }
        for (InteractionType key : KEYS) {
            InteractionContext context = InteractionContext.forInteraction(null, ref, key, store);
            Item item = context.getOriginalItemType();
            boolean rune = context.getHeldItemSectionId() == InventoryComponent.ABILITIES_SECTION_ID;
            if (unanswered(key, rune, item != null, item == null ? Map.of() : item.getInteractions())) {
                keys.add(key);
            }
        }
        return keys;
    }

    /** {@code present} is false for an empty hand, which the unarmed interactions answer, or an unusable rune. */
    static boolean unanswered(
            InteractionType key, boolean rune, boolean present, Map<InteractionType, String> interactions) {
        return rune ? !present : present && !interactions.containsKey(key);
    }
}
