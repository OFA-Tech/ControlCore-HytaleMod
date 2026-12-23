package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.DynamicTest.dynamicTest;

import com.hypixel.hytale.server.core.asset.type.item.config.Item;
import com.hypixel.hytale.server.core.inventory.ItemStack;
import com.hypixel.hytale.server.core.inventory.container.ItemContainer;
import com.hypixel.hytale.server.core.inventory.container.SimpleItemContainer;
import com.hypixel.hytale.server.core.inventory.container.SortType;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DynamicTest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestFactory;

class InventoryWindowsTest {

    private interface Move {
        void run(ItemContainer shown, ItemContainer mine);
    }

    @Test
    void itShowsTheLiveSlots() {
        ItemContainer theirs = holding(2, "Rock", 5);
        ItemContainer shown = InventoryWindows.lookOnly(theirs);
        assertThat(shown.getItemStack((short) 2).getItemId()).isEqualTo("Rock");

        theirs.setItemStackForSlot((short) 3, new Stack("Stick", 1));

        assertThat(shown.getItemStack((short) 3).getItemId()).isEqualTo("Stick");
    }

    @TestFactory
    Stream<DynamicTest> nothingMoves() {
        Map<String, Move> moves = new LinkedHashMap<>();
        moves.put("drag out", (shown, mine) -> shown.moveItemStackFromSlotToSlot((short) 2, 5, mine, (short) 1));
        moves.put(
                "drag out onto an item",
                (shown, mine) -> shown.moveItemStackFromSlotToSlot((short) 2, 5, mine, (short) 0));
        moves.put("drag in", (shown, mine) -> mine.moveItemStackFromSlotToSlot((short) 0, 3, shown, (short) 0));
        moves.put(
                "drag in onto an item",
                (shown, mine) -> mine.moveItemStackFromSlotToSlot((short) 0, 3, shown, (short) 2));
        moves.put("drag inside", (shown, mine) -> shown.moveItemStackFromSlotToSlot((short) 2, 5, shown, (short) 0));
        moves.put("quick move out", (shown, mine) -> shown.moveItemStackFromSlot((short) 2, 5, mine));
        moves.put("quick move in", (shown, mine) -> mine.moveItemStackFromSlot((short) 0, 3, shown));
        moves.put("take all", (shown, mine) -> shown.moveAllItemStacksTo(mine));
        moves.put("put all", (shown, mine) -> mine.moveAllItemStacksTo(shown));
        moves.put("quick stack out", (shown, mine) -> shown.quickStackTo(mine));
        moves.put("quick stack in", (shown, mine) -> mine.quickStackTo(shown));
        moves.put("combine out", (shown, mine) -> shown.combineItemStacksIntoSlot(mine, (short) 0));
        moves.put("combine in", (shown, mine) -> mine.combineItemStacksIntoSlot(shown, (short) 2));
        moves.put("drop", (shown, mine) -> shown.removeItemStackFromSlot((short) 2, 5));
        moves.put("sort", (shown, mine) -> shown.sortItems(SortType.NAME));
        moves.put("move the whole slot out", (shown, mine) -> shown.moveItemStackFromSlot((short) 2, mine));
        moves.put(
                "move to any of", (shown, mine) -> shown.moveItemStackFromSlot((short) 2, new ItemContainer[] {mine}));
        return Stream.of("Stick", "Rock")
                .flatMap(item -> moves.entrySet().stream()
                        .map(move -> dynamicTest(move.getKey() + " holding " + item, () -> {
                            ItemContainer theirs = holding(2, "Rock", 5);
                            ItemContainer mine = holding(0, item, 3);

                            move.getValue().run(InventoryWindows.lookOnly(theirs), mine);

                            assertHolds(theirs, 2, "Rock", 5);
                            assertHolds(mine, 0, item, 3);
                        })));
    }

    private static ItemContainer holding(int slot, String item, int amount) {
        ItemContainer container = new SimpleItemContainer((short) 4);
        container.setItemStackForSlot((short) slot, new Stack(item, amount));
        return container;
    }

    private static void assertHolds(ItemContainer container, int slot, String item, int amount) {
        for (short i = 0; i < container.getCapacity(); i++) {
            ItemStack stack = container.getItemStack(i);
            if (i == slot) {
                assertThat(stack.getItemId()).isEqualTo(item);
                assertThat(stack.getQuantity()).isEqualTo(amount);
            } else {
                assertThat(stack).isNull();
            }
        }
    }

    /** The public constructors look the item up in the game's assets, which only a running server has. */
    private static final class Stack extends ItemStack {

        Stack(String id, int amount) {
            itemId = id;
            quantity = amount;
        }

        @Override
        public Item getItem() {
            return Item.UNKNOWN;
        }

        @Override
        public ItemStack withQuantity(int amount) {
            return amount == 0 ? null : new Stack(itemId, amount);
        }
    }
}
