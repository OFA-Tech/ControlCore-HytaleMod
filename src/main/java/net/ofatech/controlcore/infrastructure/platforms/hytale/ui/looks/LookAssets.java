package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import com.hypixel.hytale.server.core.asset.AssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAsset;
import com.hypixel.hytale.server.core.asset.common.CommonAssetModule;
import com.hypixel.hytale.server.core.asset.common.CommonAssetRegistry;
import java.lang.foreign.MemorySegment;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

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
