package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.event.ChangeRecorded;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChangeEventsRuntimeTest extends RuntimeTestBase {

    private final List<ChangeRecord> heard = new ArrayList<>();
    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        ControlCoreApi.get().events().subscribe(ChangeRecorded.class, event -> heard.add(event.change()));
    }

    @Test
    void modsHearAPlayerChangeWithWhoMadeItAndCanFindItInTheHistory() {
        platform.commands.run("cc-death-rule", admin, Map.of("player", "Admin", "rule", "keep"));

        assertThat(heard).singleElement().satisfies(change -> {
            assertThat(change.kind()).isEqualTo(ChangeRecord.Kind.PLAYER);
            assertThat(change.actor().player()).contains(admin.id());
            assertThat(change.newValue()).isEqualTo("keep");
        });
        assertThat(ControlCoreApi.get().history().list(java.util.Optional.empty(), "", 1))
                .singleElement()
                .satisfies(
                        listed -> assertThat(listed.id()).isEqualTo(heard.get(0).id()));
    }

    @Test
    void nothingIsHeardWhenNothingChanged() {
        platform.commands.run("cc-death-rule", admin, Map.of("player", "Admin", "rule", "default"));

        assertThat(heard).isEmpty();
    }

    @Test
    void aModListsOnlyItsOwnKeysOfAPlayer() {
        PlayerDataApi data = ControlCoreApi.get().playerData();
        data.put(admin.id(), "helixcore", "genome", "a");
        data.put(admin.id(), "helixcore", "quests", "b");
        data.put(admin.id(), "helixcore2", "other", "c");

        assertThat(data.keys(admin.id(), "helixcore")).containsExactlyInAnyOrder("genome", "quests");
        assertThat(data.keys(admin.id(), "nobody")).isEmpty();
    }
}
