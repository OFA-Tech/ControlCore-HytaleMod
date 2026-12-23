package net.ofatech.controlcore.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import net.ofatech.controlcore.domain.model.ServerSettings;
import net.ofatech.controlcore.domain.model.serverconfig.ConfigEntry;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.fakes.FakeServerConfiguration;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class DeathRuleConfigurationTest {

    private final FakeServerConfiguration game =
            new FakeServerConfiguration(new ServerSettings("Test", "", false, 10, 5, Duration.ofMinutes(1)));
    private final FakeSettingStore store = new FakeSettingStore();
    private final DeathRuleConfiguration config =
            new DeathRuleConfiguration(game, new DeathRuleRows(store, new RecordingLog()));

    @Test
    void theDeathRowsFollowTheGamesOwnRows() {
        assertThat(config.entries().subList(0, game.entries().size())).isEqualTo(game.entries());
        assertThat(config.entries().stream().skip(game.entries().size()))
                .extracting(ConfigEntry::path, ConfigEntry::value)
                .containsExactly(
                        tuple("DeathRule", "default"), tuple("DeathItemsLost", "50"), tuple("DeathGearWear", "10"));
    }

    @Test
    void otherKeysStillReachTheGame() {
        assertThat(config.write("MaxViewRadius", "12").isSuccess()).isTrue();

        assertThat(game.writes).containsExactly("MaxViewRadius=12");
        assertThat(store.values).isEmpty();
    }

    @Test
    void aChangedRowIsSavedAtOnceAndNeverReachesTheGame() {
        assertThat(config.write("DeathRule", "custom").value().value()).isEqualTo("custom");
        assertThat(config.write("DeathItemsLost", "0").value().value()).isEqualTo("0");

        assertThat(store.values)
                .containsEntry(SettingId.of("server:deathrule"), "custom")
                .containsEntry(SettingId.of("server:deathitemslost"), "0");
        assertThat(store.flushes).isEqualTo(2);
        assertThat(game.writes).isEmpty();
        assertThat(value("DeathRule")).isEqualTo("custom");
    }

    @Test
    void goingBackToTheDefaultForgetsTheSavedValue() {
        config.write("DeathRule", "keep");
        config.write("DeathGearWear", "99");

        config.write("DeathRule", "default");
        config.write("DeathGearWear", "10");

        assertThat(store.values).isEmpty();
    }

    @Test
    void valuesOutsideTheChoicesAreRefusedAndNothingIsSaved() {
        assertThat(config.write("DeathItemsLost", "101").isFailure()).isTrue();
        assertThat(config.write("DeathGearWear", "-1").isFailure()).isTrue();
        assertThat(config.write("DeathItemsLost", "half").isFailure()).isTrue();
        assertThat(config.write("DeathRule", "maybe").isFailure()).isTrue();

        assertThat(store.values).isEmpty();
    }

    @Test
    void aSavedValueThatCannotBeReadShowsTheDefault() {
        store.put(SettingId.of("server:deathrule"), "maybe");
        store.put(SettingId.of("server:deathitemslost"), "lots");

        assertThat(value("DeathRule")).isEqualTo("default");
        assertThat(value("DeathItemsLost")).isEqualTo("50");
    }

    private String value(String path) {
        return config.entries().stream()
                .filter(entry -> entry.path().equals(path))
                .findFirst()
                .orElseThrow()
                .value();
    }
}
