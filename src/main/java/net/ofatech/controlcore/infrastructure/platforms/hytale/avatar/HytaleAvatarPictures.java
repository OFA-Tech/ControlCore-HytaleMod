package net.ofatech.controlcore.infrastructure.platforms.hytale.avatar;

import com.hypixel.hytale.common.util.ArrayUtil;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.packets.setup.AssetFinalize;
import com.hypixel.hytale.protocol.packets.setup.AssetInitialize;
import com.hypixel.hytale.protocol.packets.setup.AssetPart;
import com.hypixel.hytale.protocol.packets.setup.RequestCommonAssetsRebuild;
import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import java.io.InputStream;
import java.lang.foreign.MemorySegment;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.ports.game.AvatarPictures;

public final class HytaleAvatarPictures implements AvatarPictures {

    private static final String SOURCE = "https://hyvatar.io/render/";
    private static final int MAX_BYTES = 256 * 1024;
    private static final HttpClient HTTP =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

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

    @Override
    public Optional<byte[]> download(String name, AvatarRequest.Shot shot, int degrees, int pixels) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(SOURCE
                            + (shot == AvatarRequest.Shot.FULL ? "full/" : "")
                            + URLEncoder.encode(name, StandardCharsets.UTF_8).replace("+", "%20")
                            + "?size=" + pixels
                            + (degrees == 0 ? "" : "&rotate=" + degrees)))
                    .timeout(Duration.ofSeconds(8))
                    .header("Accept", "image/png")
                    .GET()
                    .build();
            HttpResponse<InputStream> response = HTTP.send(request, HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream stream = response.body()) {
                // One byte over the limit is read, so that the caller can tell a too large picture and refuse it.
                return response.statusCode() == 200 ? Optional.of(stream.readNBytes(MAX_BYTES + 1)) : Optional.empty();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception e) {
            return Optional.empty();
        }
    }

    @Override
    public Optional<byte[]> recolour(byte[] png, AvatarRequest.Look look) {
        return Recolour.apply(png, look);
    }

    // shortcut: one rebuild for each picture; batch them if the in-game check shows it stutters.
    @Override
    public void send(PlayerId to, String texturePath, byte[] png) {
        PlayerRef viewer = Universe.get().getPlayer(to.value());
        if (viewer == null || !viewer.isValid()) {
            return;
        }
        CommonAsset asset = new Head(texturePath, png);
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
}
