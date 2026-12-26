package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;

public final class FakePlayerAdmin implements PlayerAdmin {

    public final Map<PlayerId, String> modes = new ConcurrentHashMap<>();
    public final List<String> kicked = new ArrayList<>();
    public final List<String> teleports = new ArrayList<>();
    public final Map<PlayerId, List<Item>> inventories = new ConcurrentHashMap<>();
    public final List<PlayerId> inventoryReads = new ArrayList<>();
    public final List<String> opened = new ArrayList<>();
    public final List<PlayerId> closed = new ArrayList<>();
    public final Map<PlayerId, PlayerId> looking = new ConcurrentHashMap<>();
    public volatile Look look = Look.OPENED;
    public volatile Runnable onKick = () -> {};

    @Override
    public OptionalInt ping(PlayerId player) {
        return OptionalInt.of(42);
    }

    @Override
    public boolean kick(PlayerId player, String reason) {
        kicked.add(player + ":" + reason);
        onKick.run();
        return true;
    }

    @Override
    public CompletableFuture<Optional<String>> gameMode(PlayerId player) {
        return CompletableFuture.completedFuture(Optional.of(modes.getOrDefault(player, ADVENTURE)));
    }

    @Override
    public CompletableFuture<Boolean> setGameMode(PlayerId player, String mode) {
        if (failGameMode) {
            return CompletableFuture.completedFuture(false);
        }
        modes.put(player, mode);
        return CompletableFuture.completedFuture(true);
    }

    @Override
    public CompletableFuture<Optional<List<Section>>> sections(PlayerId player) {
        inventoryReads.add(player);
        return CompletableFuture.completedFuture(Optional.ofNullable(inventories.get(player))
                .map(items -> items.stream()
                        .collect(Collectors.groupingBy(Item::section, LinkedHashMap::new, Collectors.toList()))
                        .entrySet()
                        .stream()
                        .map(section -> new Section(section.getKey(), 9, section.getValue()))
                        .toList()));
    }

    @Override
    public CompletableFuture<Look> openInventory(PlayerId viewer, PlayerId owner) {
        if (look == Look.OPENED) {
            opened.add(viewer + "->" + owner);
            looking.put(viewer, owner);
        }
        return CompletableFuture.completedFuture(look);
    }

    @Override
    public void closeInventories(PlayerId player) {
        closed.add(player);
        looking.entrySet()
                .removeIf(
                        look -> look.getKey().equals(player) || look.getValue().equals(player));
    }

    @Override
    public void stopLooking(PlayerId viewer) {
        looking.remove(viewer);
    }

    @Override
    public Map<PlayerId, PlayerId> openInventories() {
        return Map.copyOf(looking);
    }

    @Override
    public CompletableFuture<Boolean> teleport(PlayerId player, PlayerId to) {
        teleports.add(player + "->" + to);
        Runnable land = () -> spots.put(player, spots.getOrDefault(to, new Spot("default", 0, 64, 0)));
        if (holdAnswers) {
            CompletableFuture<Boolean> done = new CompletableFuture<>();
            answers.add(() -> {
                boolean took = !failTeleports;
                if (took) {
                    land.run();
                }
                done.complete(took);
            });
            return done;
        }
        if (failTeleports) {
            return CompletableFuture.completedFuture(false);
        }
        if (landLate) {
            landings.add(land);
        } else {
            land.run();
        }
        return CompletableFuture.completedFuture(true);
    }

    /** The game refuses the move. */
    public volatile boolean failTeleports;
    /** The answer comes, and the player arrives, only when a test runs {@link #answers}. */
    public volatile boolean holdAnswers;
    /** The answer comes at once, as Hytale's does, and the player arrives only when a test runs {@link #landings}. */
    public volatile boolean landLate;

    public final List<Runnable> answers = new ArrayList<>();
    public final List<Runnable> landings = new ArrayList<>();

    public final Map<PlayerId, Spot> spots = new ConcurrentHashMap<>();
    public final List<Map.Entry<PlayerId, Spot>> moved = new ArrayList<>();
    public final Set<PlayerId> dead = new HashSet<>();
    /** Players nobody may arrive beside. */
    public final Set<PlayerId> unsafe = new HashSet<>();
    /** Players whose place the server cannot tell. */
    public final Set<PlayerId> unknown = new HashSet<>();

    public final Set<PlayerId> mounted = new HashSet<>();
    /** Players whose world does not run the task: the answer comes when a test runs {@link #late}. */
    public final Set<PlayerId> stuck = new HashSet<>();

    public final List<Runnable> late = new ArrayList<>();
    /** Players whose world is closing and throws on every task, and those where only the move is refused. */
    public final Set<PlayerId> closing = new HashSet<>();

    public final Set<PlayerId> refusesMoves = new HashSet<>();

    @Override
    public CompletableFuture<Optional<Stance>> stance(PlayerId player) {
        if (closing.contains(player)) {
            throw new IllegalStateException("World thread is not accepting tasks");
        }
        if (stuck.contains(player)) {
            CompletableFuture<Optional<Stance>> answer = new CompletableFuture<>();
            late.add(() -> answer.complete(now(player)));
            return answer;
        }
        return CompletableFuture.completedFuture(now(player));
    }

    private Optional<Stance> now(PlayerId player) {
        if (unknown.contains(player)) {
            return Optional.empty();
        }
        Spot at = spots.getOrDefault(player, new Spot("default", 0, 64, 0));
        return Optional.of(new Stance(at, dead.contains(player), !unsafe.contains(player), mounted.contains(player)));
    }

    @Override
    public CompletableFuture<Boolean> teleportTo(PlayerId player, Spot spot, BooleanSupplier claim) {
        if (refusesMoves.contains(player)) {
            throw new IllegalStateException("World thread is not accepting tasks");
        }
        CompletableFuture<Boolean> done = new CompletableFuture<>();
        Runnable move = () -> {
            boolean wanted = claim.getAsBoolean();
            if (wanted) {
                moved.add(Map.entry(player, spot));
            }
            done.complete(wanted);
        };
        if (holdMoves) {
            late.add(move);
        } else {
            move.run();
        }
        return done;
    }

    /** The world takes the move and runs it only when the test says so. */
    public boolean holdMoves;

    public final List<String> heldBack = new ArrayList<>();
    public volatile boolean failGameMode;

    public boolean spotFails;

    @Override
    public CompletableFuture<Optional<Spot>> spot(PlayerId player) {
        if (spotFails) {
            return CompletableFuture.failedFuture(new IllegalStateException("world gone"));
        }
        return CompletableFuture.completedFuture(
                Optional.of(spots.getOrDefault(player, new Spot("default", 0, 64, 0))));
    }

    @Override
    public CompletableFuture<Boolean> keepAt(PlayerId player, Spot spot) {
        Spot now = spots.getOrDefault(player, spot);
        if (now.equals(spot)) {
            return CompletableFuture.completedFuture(false);
        }
        heldBack.add(player + "@" + spot.x() + "," + spot.y() + "," + spot.z());
        spots.put(player, spot);
        return CompletableFuture.completedFuture(true);
    }
}
