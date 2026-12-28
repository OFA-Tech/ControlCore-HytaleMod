package net.ofatech.controlcore.application.avatar;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.api.AvatarApi;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.ports.game.AvatarPictures;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;

/** Player pictures: what is fetched, kept and sent, and which of a viewer's fixed texture names holds which. */
@AutoService(AvatarApi.class)
public final class AvatarService implements AvatarApi {

    private static final int AT_ONCE = 4;
    private static final int WAITING = 64;
    private static final int KEPT = 512;
    private static final int KEPT_BYTES = 16 * 1024 * 1024;
    private static final int MAX_BYTES = 256 * 1024;
    private static final int HELD = 8;
    private static final int HEADS = 24;
    private static final int FULLS = 4;
    private static final int HEADER = 24;
    private static final long PNG = 0x89504E470D0A1A0AL;
    private static final Duration KEEP = Duration.ofHours(6);
    private static final Duration RETRY = Duration.ofMinutes(10);

    private record Picture(String name, AvatarRequest.Shot shot, AvatarRequest.Angle angle, AvatarRequest.Size size) {}

    private record Drawn(Picture picture, AvatarRequest.Look look) {}

    private record Kept(Optional<byte[]> png, Instant until) {}

    private static final class Slot {
        private final int index;
        private int holds;

        private Slot(int index) {
            this.index = index;
        }
    }

    private static final class Viewer {
        private final Object connection;
        private final Map<AvatarRequest.Shot, LinkedHashMap<Drawn, Slot>> slots = new HashMap<>();
        private int held;

        private Viewer(Object connection) {
            this.connection = connection;
        }
    }

    private final AvatarPictures pictures;
    private final BansService bans;
    private final PlayerDirectory directory;
    private final Players players;
    private final Scheduler scheduler;
    private final Clock clock;
    private final ActingPlayers acting;

    private final LinkedHashMap<Picture, Kept> kept = new LinkedHashMap<>();
    private final Map<Picture, CompletableFuture<Optional<byte[]>>> loading = new HashMap<>();
    private final Queue<Picture> waiting = new ArrayDeque<>();
    private int running;
    private int keptBytes;
    private final Map<PlayerId, Viewer> viewers = new HashMap<>();

    public AvatarService(
            AvatarPictures pictures,
            BansService bans,
            PlayerDirectory directory,
            Players players,
            Scheduler scheduler,
            Clock clock,
            ActingPlayers acting) {
        this.pictures = pictures;
        this.bans = bans;
        this.directory = directory;
        this.players = players;
        this.scheduler = scheduler;
        this.clock = clock;
        this.acting = acting;
    }

    @Override
    public CompletionStage<Optional<Avatar>> show(PlayerId viewer, AvatarRequest request) {
        return show(viewer, request, true);
    }

    /** For ControlCore's own pages: nothing is held, so the oldest picture makes room for the next. */
    public CompletionStage<Optional<Avatar>> forScreen(PlayerId viewer, PlayerId of, AvatarRequest.Shot shot) {
        AvatarRequest request = AvatarRequest.of(of, shot);
        return show(
                viewer, shot == AvatarRequest.Shot.FULL ? request.withSize(AvatarRequest.Size.LARGE) : request, false);
    }

    @Override
    public AvatarApi actingFor(PlayerId player) {
        ActingPlayers.Acting who = acting.of(player);
        return new AvatarApi() {
            @Override
            public CompletionStage<Optional<Avatar>> show(PlayerId viewer, AvatarRequest request) {
                return who.ownOrAdmin(viewer)
                        ? AvatarService.this.show(viewer, request)
                        : CompletableFuture.completedFuture(Optional.empty());
            }

            @Override
            public AvatarApi actingFor(PlayerId other) {
                return AvatarService.this.actingFor(other);
            }
        };
    }

    private CompletionStage<Optional<Avatar>> show(PlayerId viewer, AvatarRequest request, boolean hold) {
        if (!bans.showHeads() || players.connection(viewer).isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return name(request.player()).thenCompose(found -> {
            if (found.isEmpty()) {
                return CompletableFuture.completedFuture(Optional.<Avatar>empty());
            }
            boolean head = request.shot() == AvatarRequest.Shot.HEAD;
            Picture picture = new Picture(
                    found.get().strip().toLowerCase(Locale.ROOT),
                    head ? AvatarRequest.Shot.HEAD : AvatarRequest.Shot.FULL,
                    request.angle(),
                    request.size());
            Drawn drawn = new Drawn(picture, request.look());
            return fetch(picture)
                    .thenApply(png -> png.flatMap(bytes -> pictures.recolour(bytes, request.look()))
                            .flatMap(bytes -> place(viewer, request.shot(), drawn, bytes, hold)));
        });
    }

    private CompletableFuture<Optional<String>> name(PlayerId player) {
        String stored = directory.nameOf(player);
        return stored.equals(player.value().toString())
                ? bans.resolve(player)
                : CompletableFuture.completedFuture(Optional.of(stored));
    }

    private CompletableFuture<Optional<byte[]>> fetch(Picture picture) {
        CompletableFuture<Optional<byte[]>> result;
        synchronized (this) {
            Kept known = kept.get(picture);
            if (known != null && known.until().isAfter(clock.now())) {
                return CompletableFuture.completedFuture(known.png());
            }
            result = loading.get(picture);
            if (result != null) {
                return result;
            }
            if (waiting.size() >= WAITING) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            result = new CompletableFuture<>();
            loading.put(picture, result);
            waiting.add(picture);
        }
        startNext();
        return result;
    }

    private void startNext() {
        while (true) {
            Picture next;
            synchronized (this) {
                if (running >= AT_ONCE || waiting.isEmpty()) {
                    return;
                }
                next = waiting.remove();
                running++;
            }
            scheduler.runApart(() -> load(next));
        }
    }

    private void load(Picture picture) {
        boolean asked = false;
        Optional<byte[]> png = Optional.empty();
        try {
            if (bans.showHeads()) {
                asked = true;
                png = pictures.download(
                                picture.name(),
                                picture.shot(),
                                picture.angle().degrees(),
                                picture.size().pixels())
                        .filter(bytes -> fits(bytes, picture.size().pixels()));
            }
        } finally {
            CompletableFuture<Optional<byte[]>> result;
            synchronized (this) {
                running--;
                if (asked) {
                    keep(picture, png);
                }
                result = loading.remove(picture);
            }
            result.complete(png);
            startNext();
        }
    }

    /** Read from the PNG's header, so that nothing later unpacks a picture larger than was asked for. */
    private static boolean fits(byte[] png, int pixels) {
        if (png.length < HEADER || png.length > MAX_BYTES) {
            return false;
        }
        java.nio.ByteBuffer header = java.nio.ByteBuffer.wrap(png);
        int width = header.getInt(16);
        int height = header.getInt(20);
        return header.getLong(0) == PNG && width > 0 && width <= pixels && height > 0 && height <= pixels;
    }

    private void keep(Picture picture, Optional<byte[]> png) {
        forget(kept.remove(picture));
        kept.put(picture, new Kept(png, clock.now().plus(png.isPresent() ? KEEP : RETRY)));
        keptBytes += png.map(bytes -> bytes.length).orElse(0);
        Iterator<Kept> oldest = kept.values().iterator();
        while (kept.size() > KEPT || keptBytes > KEPT_BYTES) {
            Kept gone = oldest.next();
            oldest.remove();
            forget(gone);
        }
    }

    private void forget(Kept gone) {
        if (gone != null) {
            keptBytes -= gone.png().map(bytes -> bytes.length).orElse(0);
        }
    }

    private Optional<Avatar> place(PlayerId to, AvatarRequest.Shot shot, Drawn drawn, byte[] png, boolean hold) {
        Optional<Object> connection = players.connection(to);
        if (!bans.showHeads() || connection.isEmpty()) {
            return Optional.empty();
        }
        synchronized (viewers) {
            viewers.keySet().removeIf(id -> players.connection(id).isEmpty());
            Viewer viewer = viewers.get(to);
            if (viewer == null || viewer.connection != connection.get()) {
                viewer = new Viewer(connection.get());
                viewers.put(to, viewer);
            }
            if (hold && viewer.held >= HELD) {
                return Optional.empty();
            }
            LinkedHashMap<Drawn, Slot> slots =
                    viewer.slots.computeIfAbsent(drawn.picture().shot(), unused -> new LinkedHashMap<>());
            boolean head = drawn.picture().shot() == AvatarRequest.Shot.HEAD;
            String file = "Pages/ControlCore/Heads/" + (head ? "Head" : "Full");
            // One full-body place is never held, so that ControlCore's own pages always find one.
            if (hold
                    && !head
                    && !held(slots.get(drawn))
                    && slots.values().stream().filter(AvatarService::held).count() >= FULLS - 1) {
                return Optional.empty();
            }
            Slot slot = slots.remove(drawn);
            boolean send = slot == null;
            if (send) {
                Optional<Slot> free = free(slots, head ? HEADS : FULLS);
                if (free.isEmpty()) {
                    return Optional.empty();
                }
                slot = free.get();
            }
            slots.put(drawn, slot);
            String texture = file + (slot.index + 1) + ".png";
            if (send) {
                pictures.send(to, texture, png);
            }
            int pixels = drawn.picture().size().pixels();
            boolean bust = shot == AvatarRequest.Shot.BUST;
            // Head and chest of hyvatar's full render: the middle half across, from a sixteenth down.
            return Optional.of(new Avatar(
                    texture,
                    bust ? pixels / 4 : 0,
                    bust ? pixels / 16 : 0,
                    bust ? pixels / 2 : pixels,
                    bust ? pixels / 2 : pixels,
                    hold ? hold(viewer, slot) : () -> {}));
        }
    }

    private static boolean held(Slot slot) {
        return slot != null && slot.holds > 0;
    }

    private static Optional<Slot> free(Map<Drawn, Slot> slots, int count) {
        if (slots.size() < count) {
            for (int index = 0; index < count; index++) {
                int wanted = index;
                if (slots.values().stream().noneMatch(slot -> slot.index == wanted)) {
                    return Optional.of(new Slot(index));
                }
            }
        }
        Iterator<Slot> oldest = slots.values().iterator();
        while (oldest.hasNext()) {
            Slot slot = oldest.next();
            if (slot.holds == 0) {
                oldest.remove();
                return Optional.of(new Slot(slot.index));
            }
        }
        return Optional.empty();
    }

    private Runnable hold(Viewer viewer, Slot slot) {
        slot.holds++;
        viewer.held++;
        AtomicBoolean released = new AtomicBoolean();
        return () -> {
            if (released.compareAndSet(false, true)) {
                synchronized (viewers) {
                    slot.holds--;
                    viewer.held--;
                }
            }
        };
    }
}
