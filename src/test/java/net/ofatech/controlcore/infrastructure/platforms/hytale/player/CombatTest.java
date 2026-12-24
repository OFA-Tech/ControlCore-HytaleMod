package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.server.core.modules.entity.damage.Damage;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import org.junit.jupiter.api.Test;

class CombatTest {

    private static final Instant NOW = Instant.parse("2026-12-24T12:00:00Z");
    private static final Duration DELAY = Duration.ofSeconds(8);

    private final PlayerId player = PlayerId.of(UUID.randomUUID());
    private final CombatTimes times = new CombatTimes();
    private final Ref<EntityStore> victim = new Ref<>(null, 1);
    private final Ref<EntityStore> attacker = new Ref<>(null, 2);

    @Test
    void combatLastsAsLongAsTheGameSaysAfterTheLastHit() {
        assertThat(times.inCombat(player, NOW)).isFalse();

        times.hit(player, DELAY, NOW);
        assertThat(times.inCombat(player, NOW.plusSeconds(7))).isTrue();
        assertThat(times.inCombat(player, NOW.plusSeconds(8))).isFalse();

        times.hit(player, DELAY, NOW);
        times.hit(player, DELAY, NOW.plusSeconds(5));
        assertThat(times.inCombat(player, NOW.plusSeconds(12))).isTrue();
    }

    @Test
    void aWorldWithoutADelayUsesHytalesDefault() {
        times.hit(player, null, NOW);
        assertThat(times.inCombat(player, NOW.plusSeconds(4))).isTrue();
        assertThat(times.inCombat(player, NOW.plusSeconds(5))).isFalse();
    }

    @Test
    void fallingChokingAndTheEnvironmentHaveNoAttacker() {
        assertThat(CombatSystem.attacker(Damage.NULL_SOURCE, victim)).isEmpty();
        assertThat(CombatSystem.attacker(new Damage.EnvironmentSource("test.key"), victim))
                .isEmpty();
    }

    @Test
    void aHitAndAShotCountForTheOneBehindThem() {
        assertThat(CombatSystem.attacker(new Damage.EntitySource(attacker), victim))
                .containsSame(attacker);
        assertThat(CombatSystem.attacker(new Damage.ProjectileSource(attacker, new Ref<>(null, 3)), victim))
                .containsSame(attacker);
    }

    @Test
    void hurtingYourselfIsNoCombat() {
        assertThat(CombatSystem.attacker(new Damage.EntitySource(victim), victim))
                .isEmpty();
    }
}
