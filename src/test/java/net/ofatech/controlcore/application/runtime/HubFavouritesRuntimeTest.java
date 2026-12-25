package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubFavouritesApi;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.FavouritesChanged;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubFavouritesRuntimeTest extends RuntimeTestBase {

    private static final String MAX = "homes:max";
    private static final String COMPACT = "homes:compact";
    private static final String SOUND = "homes:sound";
    private static final String SAVE = "mod:controlcore:favourites";

    private final List<FavouritesChanged> changes = new ArrayList<>();
    private PlayerInfo ana;
    private HubFavouritesApi favourites;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        ana = platform.players.join("Ana");
        var settings = ControlCoreApi.get().settings();
        settings.register(SettingDefinition.server("homes", "max", SettingType.integer(1, 9), 3));
        settings.register(SettingDefinition.player("homes", "compact", SettingType.bool(), false));
        settings.register(SettingDefinition.player("homes", "sound", SettingType.bool(), true));
        favourites = ControlCoreApi.get().hub().favourites();
        ControlCoreApi.get().events().subscribe(FavouritesChanged.class, changes::add);
    }

    @Test
    void theOrderIsKeptAndAddingTwiceChangesNothing() {
        addAll(SOUND, MAX, COMPACT);

        assertThat(favourites.add(ana.id(), "Homes:Max").isSuccess()).isTrue();

        assertThat(favourites.of(ana.id())).containsExactly(SOUND, MAX, COMPACT);
        assertThat(changes).hasSize(3).containsOnly(new FavouritesChanged(ana.id()));
    }

    @Test
    void movingAndRemovingChangeTheList() {
        addAll(SOUND, MAX, COMPACT);

        assertThat(favourites.move(ana.id(), COMPACT, 0).isSuccess()).isTrue();
        assertThat(favourites.of(ana.id())).containsExactly(COMPACT, SOUND, MAX);
        assertThat(favourites.move(ana.id(), COMPACT, 99).isSuccess()).isTrue();
        assertThat(favourites.of(ana.id())).containsExactly(SOUND, MAX, COMPACT);

        assertThat(favourites.remove(ana.id(), MAX).isSuccess()).isTrue();
        assertThat(favourites.of(ana.id())).containsExactly(SOUND, COMPACT);
        assertThat(favourites.move(ana.id(), MAX, 0).error().code()).isEqualTo("Hub.NotFavourite");
    }

    @Test
    void aSettingThePlayerMayNoLongerSeeIsHiddenAndKept() {
        addAll(MAX, SOUND);

        loseRights();
        assertThat(favourites.of(ana.id())).containsExactly(SOUND);
        assertThat(favourites.add(ana.id(), COMPACT).isSuccess()).isTrue();

        platform.deniedNodesFor.clear();
        assertThat(favourites.of(ana.id())).containsExactly(MAX, SOUND, COMPACT);
    }

    @Test
    void aSettingThatNoLongerExistsIsHiddenAndKept() {
        platform.playerData.put(ana.id(), SAVE, "{\"saveVersion\": 1, \"data\": [\"gone:setting\",\"homes:max\"]}");

        assertThat(favourites.of(ana.id())).containsExactly(MAX);
        assertThat(favourites.add(ana.id(), SOUND).isSuccess()).isTrue();

        assertThat(platform.playerData.get(ana.id(), SAVE).orElseThrow()).contains("gone:setting");
    }

    @Test
    void aSettingThePlayerMayNotSeeOrThatIsUnknownIsRefused() {
        loseRights();

        assertThat(favourites.add(ana.id(), MAX).error().code()).isEqualTo("Settings.UnknownSetting");
        assertThat(favourites.add(ana.id(), "no:such").error().code()).isEqualTo("Settings.UnknownSetting");
        assertThat(favourites.add(ana.id(), "nonsense").error().code()).isEqualTo("Settings.InvalidId");
        assertThat(changes).isEmpty();
    }

    @Test
    void afterThirtyFavouritesTheNextIsRefused() {
        for (int number = 0; number < 30; number++) {
            String key = "extra-" + number;
            ControlCoreApi.get().settings().register(SettingDefinition.player("homes", key, SettingType.bool(), false));
            assertThat(favourites.add(ana.id(), "homes:" + key).isSuccess()).isTrue();
        }

        assertThat(favourites.add(ana.id(), MAX).error().code()).isEqualTo("Hub.TooManyFavourites");
        assertThat(favourites.of(ana.id())).hasSize(30);
    }

    @Test
    void nothingIsWrittenOverASaveThatIsProtected() {
        platform.playerData.put(ana.id(), SAVE, "{\"saveVersion\":9,\"data\":[]}");

        assertThat(favourites.add(ana.id(), MAX).error().code()).isEqualTo("Saves.Protected");
        assertThat(changes).isEmpty();
    }

    @Test
    void homeShowsThemAsTheRealSettings() {
        addAll(SOUND, MAX);
        assertThat(platform.commands.run("cc-hub", ana, Map.of()).isSuccess()).isTrue();

        List<HubElement> home = platform.controlPanel
                .lastContent
                .hub()
                .open(HubMenu.id(ControlPanelTab.HOME))
                .elements();

        assertThat(home.stream()
                        .filter(HubElement.SettingRow.class::isInstance)
                        .map(row -> ((HubElement.SettingRow) row).settingId()))
                .containsExactly(SOUND, MAX);
    }

    @Test
    void theCommandsAddListAndRemove() {
        Map<String, Object> max = Map.of("setting", MAX);

        assertThat(platform.commands.run("cc-favourite-add", ana, max).isSuccess())
                .isTrue();
        assertThat(list()).contains(MAX);
        assertThat(platform.commands.run("cc-favourite-remove", ana, max).isSuccess())
                .isTrue();
        assertThat(list()).doesNotContain(MAX);
        assertThat(platform.commands
                        .run("cc-favourite-remove", ana, max)
                        .error()
                        .code())
                .isEqualTo("Hub.NotFavourite");
    }

    private String list() {
        return platform.commands
                .run("cc-favourites", ana, Map.of())
                .value()
                .text()
                .orElseThrow();
    }

    private void addAll(String... ids) {
        for (String id : ids) {
            assertThat(favourites.add(ana.id(), id).isSuccess()).as(id).isTrue();
        }
    }

    private void loseRights() {
        platform.deniedNodesFor.put(
                ana.id(),
                List.of(
                        "admin",
                        "settings",
                        "announcements",
                        "backups",
                        "bans",
                        "players",
                        "restart",
                        "maintenance",
                        "history",
                        "history.rollback",
                        "snapshots"));
    }
}
