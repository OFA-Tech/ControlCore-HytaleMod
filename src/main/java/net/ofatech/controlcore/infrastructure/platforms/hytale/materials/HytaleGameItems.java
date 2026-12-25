package net.ofatech.controlcore.infrastructure.platforms.hytale.materials;

import com.hypixel.hytale.assetstore.event.LoadedAssetsEvent;
import com.hypixel.hytale.event.EventRegistry;
import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.event.events.BootEvent;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.domain.ports.game.GameItems;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Gives Hytale's items the tag {@code Material=controlcore:iron/bar}, which a recipe can name as its ItemTag. */
public final class HytaleGameItems implements GameItems {

    private static final String TAG = "Material";

    private final EventRegistry registry;
    private final Log log;
    private volatile boolean started;

    public HytaleGameItems(EventRegistry registry, Log log) {
        this.registry = registry;
        this.log = log;
    }

    @Override
    public Map<String, MaterialForm> items() {
        return HytaleMaterialIds.items();
    }

    @Override
    public Map<String, String> liquids() {
        return HytaleMaterialIds.liquids();
    }

    @Override
    public void markWith(Function<String, Optional<MaterialForm>> formOf) {
        // Not while the files load: an item inherits its parent's tags then, and would count as a bar it only looks
        // like.
        registry.register(BootEvent.class, (BootEvent event) -> {
            started = true;
            mark(Item.getAssetMap().getAssetMap().values(), formOf);
        });
        registry.register(LoadedAssetsEvent.class, Item.class, (LoadedAssetsEvent<String, Item, ?> event) -> {
            if (started) {
                mark(event.getLoadedAssets().values(), formOf);
            }
        });
    }

    private void mark(Collection<Item> items, Function<String, Optional<MaterialForm>> formOf) {
        markEach(
                items,
                Item::getId,
                item -> {
                    Optional<MaterialForm> form = formOf.apply(item.getId());
                    if (form.isPresent() && item.getData() != null) {
                        String value =
                                form.get().materialId() + "/" + form.get().form();
                        item.getData().putTags(Map.of(TAG, new String[] {value}));
                        item.invalidatePacketCache();
                    }
                },
                log);
    }

    static <T> void markEach(Collection<T> items, Function<T, String> idOf, Consumer<T> mark, Log log) {
        int failed = 0;
        String firstId = "";
        Throwable first = null;
        for (T item : items) {
            String id = "(unknown id)";
            try {
                id = idOf.apply(item);
                mark.accept(item);
            } catch (Throwable e) {
                Failures.throwIfFatal(e);
                failed++;
                if (first == null) {
                    firstId = id;
                    first = e;
                }
            }
        }
        if (first != null) {
            log.error(
                    "Could not mark " + failed + " of Hytale's items with their material, so recipes cannot ask for"
                            + " them; the first is " + firstId,
                    first);
        }
    }
}
