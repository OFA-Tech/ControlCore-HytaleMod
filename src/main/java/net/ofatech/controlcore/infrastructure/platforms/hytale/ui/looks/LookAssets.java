package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import com.hypixel.hytale.common.util.ArrayUtil;
import com.hypixel.hytale.protocol.ToClientPacket;
import com.hypixel.hytale.protocol.packets.setup.AssetFinalize;
import com.hypixel.hytale.protocol.packets.setup.AssetInitialize;
import com.hypixel.hytale.protocol.packets.setup.AssetPart;
import com.hypixel.hytale.protocol.packets.setup.RequestCommonAssetsRebuild;
import com.hypixel.hytale.server.core.asset.AssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.asset.common.CommonAssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import com.hypixel.hytale.server.core.universe.Universe;
import java.lang.foreign.MemorySegment;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;

/** Hands the looks to Hytale as if they were files in ControlCore's asset pack. */
public final class LookAssets {

    private static final String PACK = "OFATech:ControlCore";

    private LookAssets() {}

    public static void register(Map<String, byte[]> files) {
        files.forEach((path, bytes) ->
                CommonAssetModule.get().addCommonAsset(PACK, new Generated("UI/Custom/" + path, bytes)));
    }

    /** The active picture under a name below Common/, or null. */
    public static byte[] read(String name) {
        CommonAsset asset = CommonAssetRegistry.getByName(name);
        return asset == null ? null : asset.getBlob().join();
    }

    public static boolean hytales(String name) {
        return CommonAssetRegistry.hasCommonAsset(AssetModule.get().getBaseAssetPack(), name);
    }

    public static void add(String name, byte[] bytes) {
        CommonAssetModule.get().addCommonAsset(PACK, new Generated(name, bytes));
    }

    /** Sends files to one player only; the server's own copies do not change. False when the player is not there. */
    public static boolean send(PlayerId player, Map<String, byte[]> files) {
        PlayerRef ref = Universe.get().getPlayer(player.value());
        if (ref == null || files.isEmpty()) {
            return false;
        }
        files.forEach((name, content) -> {
            byte[][] parts = ArrayUtil.split(content, 2_621_440);
            ToClientPacket[] packets = new ToClientPacket[1 + parts.length];
            packets[0] = new AssetInitialize(new Generated(name, content).toPacket(), content.length);
            for (int index = 0; index < parts.length; index++) {
                packets[1 + index] = new AssetPart(parts[index]);
            }
            ref.getPacketHandler().write(packets, new AssetFinalize());
        });
        ref.getPacketHandler().writeNoCache(new RequestCommonAssetsRebuild());
        return true;
    }

    private static final class Generated extends CommonAsset {

        private final byte[] bytes;

        Generated(String name, byte[] bytes) {
            super(name, bytes);
            this.bytes = bytes;
        }

        @Override
        protected CompletableFuture<byte[]> getBlob0() {
            return CompletableFuture.completedFuture(bytes);
        }

        @Override
        protected MemorySegment readBlobPrefix(int length) {
            return MemorySegment.ofArray(bytes).asSlice(0, Math.min(length, bytes.length));
        }
    }
}
