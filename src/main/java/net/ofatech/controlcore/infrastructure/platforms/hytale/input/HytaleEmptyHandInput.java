package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import com.hypixel.hytale.assetstore.AssetRegistry;
import com.hypixel.hytale.assetstore.AssetStore;
import com.hypixel.hytale.assetstore.map.DefaultAssetMap;
import com.hypixel.hytale.component.ComponentRegistryProxy;
import com.hypixel.hytale.protocol.InteractionType;
import com.hypixel.hytale.server.core.modules.interaction.interaction.UnarmedInteractions;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.ports.game.EmptyHandInput;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class HytaleEmptyHandInput implements EmptyHandInput {

    static final String REPORT = "ControlCore_ReportKey";
    /** The charging action, put per player on an ability key that something waits to see released. */
    static final String CHARGE = "ControlCore_ChargeKey";

    private static final Map<String, Set<InteractionType>> ADDED = new LinkedHashMap<>();

    static {
        Set<InteractionType> noDefaultUse = EnumSet.of(
                InteractionType.Ability1, InteractionType.Ability2, InteractionType.Ability4, InteractionType.Dodge);
        Set<InteractionType> empty = EnumSet.copyOf(noDefaultUse);
        empty.add(InteractionType.Secondary);
        ADDED.put("Empty", empty);
        ADDED.put("Block", noDefaultUse);
        ADDED.put("Item", noDefaultUse);
    }

    private final String packKey;
    private final Log log;
    private final Map<String, Map<InteractionType, String>> originals = new HashMap<>();
    private volatile boolean on;
    private volatile BiPredicate<PlayerId, KeySignal> charges = (player, signal) -> false;

    public HytaleEmptyHandInput(String packKey, ComponentRegistryProxy<EntityStore> entities, Log log) {
        this.packKey = packKey;
        this.log = log;
        entities.registerSystem(new HeldItemKeySystem(() -> on, (player, signal) -> charges.test(player, signal)));
    }

    @Override
    public void chargeWhen(BiPredicate<PlayerId, KeySignal> when) {
        charges = when;
    }

    @Override
    public synchronized void reportAllKeys(boolean on) {
        this.on = on;
        try {
            List<UnarmedInteractions> changed = new ArrayList<>();
            for (String set : ADDED.keySet()) {
                UnarmedInteractions current = UnarmedInteractions.getAssetMap().getAsset(set);
                if (current == null) {
                    continue;
                }
                Map<InteractionType, String> base =
                        originals.computeIfAbsent(set, key -> copyOf(current.getInteractions()));
                Map<InteractionType, String> next = on ? reporting(set, base) : copyOf(base);
                if (!next.equals(copyOf(current.getInteractions()))) {
                    changed.add(withInteractions(current, next));
                }
            }
            if (changed.isEmpty()) {
                return;
            }
            AssetStore<String, UnarmedInteractions, DefaultAssetMap<String, UnarmedInteractions>> store =
                    AssetRegistry.getAssetStore(UnarmedInteractions.class);
            var result = store.loadAssets(packKey, changed);
            if (result.hasFailed()) {
                log.warn("Could not change the empty-hand interactions " + result.getFailedToLoadKeys());
                return;
            }
            log.info(
                    on
                            ? "Empty-hand keys on: right click, abilities 1 to 4 and dodge are reported with an empty hand"
                            : "Empty-hand keys off: the game's own unarmed interactions are back");
        } catch (ReflectiveOperationException | RuntimeException e) {
            log.error("Could not change the empty-hand interactions", e);
        }
    }

    static Map<InteractionType, String> reporting(String set, Map<InteractionType, String> base) {
        Map<InteractionType, String> next = copyOf(base);
        ADDED.get(set).forEach(type -> next.putIfAbsent(type, REPORT));
        if (UnarmedInteractions.DEFAULT_UNARMED_ID.equals(set)) {
            // The game's own empty-hand action here only uses a target that answers ability 3, and the press is lost.
            next.put(InteractionType.Ability3, REPORT);
        }
        return next;
    }

    private static Map<InteractionType, String> copyOf(Map<InteractionType, String> interactions) {
        Map<InteractionType, String> copy = new EnumMap<>(InteractionType.class);
        if (interactions != null) {
            copy.putAll(interactions);
        }
        return copy;
    }

    private static UnarmedInteractions withInteractions(
            UnarmedInteractions source, Map<InteractionType, String> interactions) throws ReflectiveOperationException {
        UnarmedInteractions copy = new UnarmedInteractions();
        for (String name : new String[] {"id", "data"}) {
            Field field = UnarmedInteractions.class.getDeclaredField(name);
            field.setAccessible(true);
            field.set(copy, field.get(source));
        }
        Field field = UnarmedInteractions.class.getDeclaredField("interactions");
        field.setAccessible(true);
        field.set(copy, interactions);
        return copy;
    }
}
