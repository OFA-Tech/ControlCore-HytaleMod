package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.common.util.ArrayUtil;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.packets.setup.AssetFinalize;
import com.hypixel.hytale.protocol.packets.setup.AssetInitialize;
import com.hypixel.hytale.protocol.packets.setup.AssetPart;
import com.hypixel.hytale.protocol.packets.setup.RequestCommonAssetsRebuild;
import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.io.InputStream;
import java.lang.foreign.MemorySegment;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;

final class PlayerHeads {

    enum Kind {
        HEAD("Head", 24, "", 64),
        FULL("Full", 4, "full/", 256);

        private final String file;
        private final int slots;
        private final String path;
        private final int pixels;

        Kind(String file, int slots, String path, int pixels) {
            this.file = file;
            this.slots = slots;
            this.path = path;
            this.pixels = pixels;
        }

        String texture(int slot) {
            return "Pages/ControlCore/Heads/" + file + (slot + 1) + ".png";
        }
    }

    private static final String SOURCE = "https://hyvatar.io/render/";
    private static final Duration KEEP = Duration.ofHours(6);
    private static final Duration RETRY = Duration.ofMinutes(10);
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G'};
    private static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_PICTURES = 512;
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private static final Map<Wanted, Picture> PICTURES = new ConcurrentHashMap<>();
    private static final Map<UUID, Session> SESSIONS = new ConcurrentHashMap<>();

    private record Wanted(Kind kind, String name) {}

    private record Session(Object connection, Map<Kind, Map<String, Integer>> slots) {}

    private record Picture(Optional<byte[]> png, long until) {}

    private static final class Head extends CommonAsset {

        private final byte[] png;

        Head(String texture, byte[] png) {
            super("UI/Custom/" + texture, png);
            this.png = png;
        }

        @Override
        protected CompletableFuture<byte[]> getBlob0() {
            return CompletableFuture.completedFuture(png);
        }

        @Override
        protected MemorySegment readBlobPrefix(int length) {
            return MemorySegment.ofArray(png).asSlice(0, Math.min(length, png.length));
        }
    }

    private PlayerHeads() {}

    static void forget(UUID viewer) {
        SESSIONS.remove(viewer);
    }

    static void show(PlayerRef viewer, Kind kind, String name, Consumer<String> ready) {
        if (name == null || name.isBlank() || looksLikeUuid(name)) {
            return;
        }
        String key = name.strip().toLowerCase(Locale.ROOT);
        Thread.ofVirtual().name("controlcore-head").start(() -> {
            Optional<byte[]> png = picture(new Wanted(kind, key));
            if (png.isEmpty() || !viewer.isValid()) {
                return;
            }
            Integer slot;
            boolean send;
            Map<String, Integer> slots = slotsOf(viewer, kind);
            synchronized (slots) {
                slot = slots.get(key);
                send = slot == null;
                if (send) {
                    slot = freeSlot(slots, kind.slots);
                    slots.put(key, slot);
                } else {
                    slots.put(key, slots.remove(key));
                }
            }
            if (send) {
                sendTo(viewer, new Head(kind.texture(slot), png.get()));
            }
            ready.accept(kind.texture(slot));
        });
    }

    private static Map<String, Integer> slotsOf(PlayerRef viewer, Kind kind) {
        Object connection = viewer.getPacketHandler();
        return SESSIONS.compute(
                        viewer.getUuid(),
                        (id, session) -> session != null && session.connection() == connection
                                ? session
                                : new Session(connection, new ConcurrentHashMap<>()))
                .slots()
                .computeIfAbsent(kind, unused -> new LinkedHashMap<>());
    }

    private static int freeSlot(Map<String, Integer> slots, int count) {
        if (slots.size() < count) {
            for (int slot = 0; slot < count; slot++) {
                if (!slots.containsValue(slot)) {
                    return slot;
                }
            }
        }
        String oldest = slots.keySet().iterator().next();
        return slots.remove(oldest);
    }

    private static Optional<byte[]> picture(Wanted key) {
        long now = System.currentTimeMillis();
        Picture known = PICTURES.get(key);
        if (known != null && known.until() > now) {
            return known.png();
        }
        Optional<byte[]> png = download(key);
        if (PICTURES.size() >= MAX_PICTURES) {
            PICTURES.values().removeIf(picture -> picture.until() <= now);
            if (PICTURES.size() >= MAX_PICTURES) {
                PICTURES.clear();
            }
        }
        PICTURES.put(key, new Picture(png, now + (png.isPresent() ? KEEP : RETRY).toMillis()));
        return png;
    }

    private static Optional<byte[]> download(Wanted wanted) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(SOURCE
                            + wanted.kind().path
                            + URLEncoder.encode(wanted.name(), StandardCharsets.UTF_8)
                                    .replace("+", "%20")
                            + "?size=" + wanted.kind().pixels))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "image/png")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
            byte[] body;
            try (InputStream stream = response.body()) {
                if (response.statusCode() != 200) {
                    return Optional.empty();
                }
                body = stream.readNBytes(MAX_BYTES + 1);
            }
            if (body.length < PNG.length || body.length > MAX_BYTES) {
                return Optional.empty();
            }
            for (int index = 0; index < PNG.length; index++) {
                if (body[index] != PNG[index]) {
                    return Optional.empty();
                }
            }
            return Optional.of(body);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    private static void sendTo(PlayerRef viewer, CommonAsset asset) {
        byte[] bytes = asset.getBlob().join();
        byte[][] parts = ArrayUtil.split(bytes, 2_621_440);
        ToClientPacket[] packets = new ToClientPacket[1 + parts.length];
        packets[0] = new AssetInitialize(asset.toPacket(), bytes.length);
        for (int index = 0; index < parts.length; index++) {
            packets[1 + index] = new AssetPart(parts[index]);
        }
        viewer.getPacketHandler().write(packets, new AssetFinalize());
        viewer.getPacketHandler().writeNoCache(new RequestCommonAssetsRebuild());
    }

    private static boolean looksLikeUuid(String text) {
        try {
            UUID.fromString(text.strip());
            return true;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
