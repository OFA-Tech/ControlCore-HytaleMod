package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.component.ComponentAccessor;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.protocol.packets.interface_.Page;
import com.hypixel.hytale.server.core.entity.entities.Player;
import com.hypixel.hytale.server.core.entity.entities.player.windows.ContainerWindow;
import com.hypixel.hytale.server.core.entity.entities.player.windows.ValidatedWindow;
import com.hypixel.hytale.server.core.inventory.InventoryComponent;
import com.hypixel.hytale.server.core.inventory.container.CombinedItemContainer;
import com.hypixel.hytale.server.core.inventory.container.DelegateItemContainer;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.container.filter.FilterType;
import com.hypixel.hytale.server.core.inventory.transaction.ItemStackTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveTransaction;
import com.hypixel.hytale.server.core.inventory.transaction.MoveType;
import com.hypixel.hytale.server.core.inventory.transaction.SlotTransaction;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Look;
import net.ofatech.controlcore.infrastructure.platforms.hytale.pages.HytalePages;

final class InventoryWindows {

    private final Map<PlayerId, LookWindow> open = new ConcurrentHashMap<>();

    Look open(PlayerId viewer, Ref<EntityStore> ref, Store<EntityStore> store, PlayerId owner) {
        PlayerRef ownerRef = Universe.get().getPlayer(owner.value());
        Ref<EntityStore> target = ownerRef == null ? null : ownerRef.getReference();
        Player player = store.getComponent(ref, Player.getComponentType());
        if (target == null || !target.isValid() || player == null) {
            return Look.FAILED;
        }
        if (target.getStore() != store) {
            return Look.OTHER_WORLD;
        }
        ItemContainer[] parts = Stream.of(
                        store.getComponent(target, InventoryComponent.Hotbar.getComponentType()),
                        store.getComponent(target, InventoryComponent.Storage.getComponentType()),
                        store.getComponent(target, InventoryComponent.Backpack.getComponentType()),
                        store.getComponent(target, InventoryComponent.Armor.getComponentType()),
                        store.getComponent(target, InventoryComponent.Utility.getComponentType()))
                .filter(Objects::nonNull)
                .map(InventoryComponent::getInventory)
                .filter(part -> part != null && part.getCapacity() > 0)
                .toArray(ItemContainer[]::new);
        if (parts.length == 0) {
            return Look.FAILED;
        }
        LookWindow window = new LookWindow(viewer, owner, target, lookOnly(new CombinedItemContainer(parts)));
        if (!player.getPageManager().setPageWithWindows(ref, store, Page.Bench, true, window)) {
            return Look.FAILED;
        }
        open.put(viewer, window);
        return Look.OPENED;
    }

    /** Hytale only checks open windows again when the viewer moves, so whoever leaves or changes world closes them. */
    void closeFor(PlayerId player) {
        open.values().stream()
                .filter(window -> window.viewer.equals(player) || window.owner.equals(player))
                .forEach(this::drop);
    }

    void stopLooking(PlayerId viewer) {
        LookWindow window = open.get(viewer);
        if (window != null) {
            drop(window);
        }
    }

    private void drop(LookWindow window) {
        open.remove(window.viewer, window);
        HytalePages.onWorldThread(window.getPlayerRef(), () -> close(window));
    }

    Map<PlayerId, PlayerId> looks() {
        return open.values().stream().collect(Collectors.toMap(window -> window.viewer, window -> window.owner));
    }

    private static void close(LookWindow window) {
        Ref<EntityStore> ref = window.getPlayerRef().getReference();
        if (ref == null || !ref.isValid()) {
            return;
        }
        Store<EntityStore> store = ref.getStore();
        Player player = store.getComponent(ref, Player.getComponentType());
        if (player != null && player.getWindowManager().getWindow(window.getId()) == window) {
            window.close(ref, store);
        }
    }

    /**
     * Refuses every move a client can ask for. {@code swapItems} ignores filters, but nothing in Hytale calls it.
     */
    static ItemContainer lookOnly(ItemContainer container) {
        LookOnlyContainer shown = new LookOnlyContainer(container);
        shown.setGlobalFilter(FilterType.DENY_ALL);
        return shown;
    }

    /** Hytale answers null when a filter refuses a quick move, and then throws on it; this answers "failed". */
    private static final class LookOnlyContainer extends DelegateItemContainer<ItemContainer> {

        LookOnlyContainer(ItemContainer container) {
            super(container);
        }

        @Override
        protected MoveTransaction<ItemStackTransaction> internal_moveItemStackFromSlot(
                short slot, ItemContainer to, boolean allOrNothing, boolean filter) {
            return refused(to);
        }

        @Override
        protected MoveTransaction<ItemStackTransaction> internal_moveItemStackFromSlot(
                short slot, int quantity, ItemContainer to, boolean allOrNothing, boolean filter) {
            return refused(to);
        }

        private static MoveTransaction<ItemStackTransaction> refused(ItemContainer to) {
            return new MoveTransaction<>(
                    false, SlotTransaction.FAILED_ADD, MoveType.MOVE_FROM_SELF, to, ItemStackTransaction.FAILED_ADD);
        }
    }

    private void forget(LookWindow window) {
        open.computeIfPresent(window.viewer, (viewer, current) -> current == window ? null : current);
    }

    private final class LookWindow extends ContainerWindow implements ValidatedWindow {

        private final PlayerId viewer;
        private final PlayerId owner;
        private final Ref<EntityStore> target;

        LookWindow(PlayerId viewer, PlayerId owner, Ref<EntityStore> target, ItemContainer container) {
            super(container);
            this.viewer = viewer;
            this.owner = owner;
            this.target = target;
        }

        @Override
        public boolean validate(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
            return target.isValid() && target.getStore() == ref.getStore();
        }

        @Override
        public void onClose0(Ref<EntityStore> ref, ComponentAccessor<EntityStore> accessor) {
            super.onClose0(ref, accessor);
            forget(this);
        }
    }
}
