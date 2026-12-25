package net.ofatech.controlcore.infrastructure.platforms.hytale.blocks;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.component.Archetype;
import com.hypixel.hytale.component.Component;
import com.hypixel.hytale.component.ComponentRegistry;
import com.hypixel.hytale.component.ComponentType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockBreakingDropType;
import com.hypixel.hytale.server.core.asset.type.blocktype.config.BlockGathering;
import org.junit.jupiter.api.Test;

class HytaleWorldBlocksTest {

    @Test
    void onlyAGrowingCropsOwnStateHoldsNothing() {
        ComponentRegistry<Object> registry = new ComponentRegistry<>();
        ComponentType<Object, Info> info = registry.registerComponent(Info.class, Info::new);
        ComponentType<Object, Crop> crop = registry.registerComponent(Crop.class, Crop::new);
        ComponentType<Object, Contents> contents = registry.registerComponent(Contents.class, Contents::new);

        assertThat(HytaleWorldBlocks.isCropOnly(Archetype.of(info, crop), crop, info))
                .isTrue();
        assertThat(HytaleWorldBlocks.isCropOnly(Archetype.of(info, crop, contents), crop, info))
                .isFalse();
        assertThat(HytaleWorldBlocks.isCropOnly(Archetype.of(info), crop, info)).isFalse();
    }

    @Test
    void aBlockNoToolGathersCannotBeBrokenThoughItHasGatheringData() {
        assertThat(HytaleWorldBlocks.unbreakable(null)).isTrue();
        assertThat(HytaleWorldBlocks.unbreakable(breaking("Unbreakable"))).isTrue();
        assertThat(HytaleWorldBlocks.unbreakable(breaking("Rocks"))).isFalse();
        assertThat(HytaleWorldBlocks.unbreakable(breaking(null))).isFalse();
    }

    private static BlockGathering breaking(String gatherType) {
        return new BlockGathering() {
            {
                breaking = new BlockBreakingDropType(gatherType, 0, 1, null, null);
            }
        };
    }

    private static final class Info implements Component<Object> {
        @Override
        public Component<Object> clone() {
            return new Info();
        }
    }

    private static final class Crop implements Component<Object> {
        @Override
        public Component<Object> clone() {
            return new Crop();
        }
    }

    private static final class Contents implements Component<Object> {
        @Override
        public Component<Object> clone() {
            return new Contents();
        }
    }
}
