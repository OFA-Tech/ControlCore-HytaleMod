package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.domain.model.PlayerId;

public interface PlayerAdmin {

    String ADVENTURE = "adventure";
    String CREATIVE = "creative";

    record Item(String section, int slot, String id, int quantity) {}

    record Section(String id, int capacity, List<Item> items) {

        public Section {
            items = List.copyOf(items);
        }
    }

    record Spot(String world, double x, double y, double z) {}

    /**
     * How a player stands now. {@code firmGround} is the server's own check that somebody may arrive there: a solid
     * block under the feet and no fluid at feet or head. What the player's client reports only ever makes it false.
     */
    record Stance(Spot spot, boolean dead, boolean firmGround, boolean mounted) {}

    enum Look {
        OPENED,
        OTHER_WORLD,
        FAILED
    }

    OptionalInt ping(PlayerId player);

    boolean kick(PlayerId player, String reason);

    CompletableFuture<Optional<String>> gameMode(PlayerId player);

    CompletableFuture<Boolean> setGameMode(PlayerId player, String mode);

    CompletableFuture<Boolean> teleport(PlayerId player, PlayerId to);

    CompletableFuture<Optional<List<Section>>> sections(PlayerId player);

    default CompletableFuture<Optional<List<Item>>> inventory(PlayerId player) {
        return sections(player)
                .thenApply(found -> found.map(sections -> sections.stream()
                        .flatMap(section -> section.items().stream())
                        .toList()));
    }

    CompletableFuture<Look> openInventory(PlayerId viewer, PlayerId owner);

    /** Closes what this player looks into and every look into this player. */
    void closeInventories(PlayerId player);

    /** Closes only what this player looks into. */
    void stopLooking(PlayerId viewer);

    /** Who is looking into whose inventory right now. */
    Map<PlayerId, PlayerId> openInventories();

    CompletableFuture<Optional<Spot>> spot(PlayerId player);

    /** Empty when the server cannot tell. */
    CompletableFuture<Optional<Stance>> stance(PlayerId player);

    /** False when the player is not in the spot's world: this never moves anybody between worlds. */
    CompletableFuture<Boolean> teleportTo(PlayerId player, Spot spot, BooleanSupplier claim);

    CompletableFuture<Boolean> keepAt(PlayerId player, Spot spot);
}
