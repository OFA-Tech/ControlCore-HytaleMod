package net.ofatech.controlcore.domain.ports.game;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.concurrent.CompletableFuture;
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

    void closeInventories(PlayerId player);

    /** Who is looking into whose inventory right now. */
    Map<PlayerId, PlayerId> openInventories();

    CompletableFuture<Optional<Spot>> spot(PlayerId player);

    CompletableFuture<Boolean> keepAt(PlayerId player, Spot spot);
}
