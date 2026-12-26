package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubElement.SettingRow;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.fakes.TestTexts;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubSettingClickTest {

    private static final String CLAN = "vampires:clan";

    interface Host extends HubPageTab.Host, SettingRowEditor.Host {}

    private final FakePlatform platform = new FakePlatform();
    private final ModRuntime runtime = new ModRuntime(platform, HubSettingClickTest.class.getClassLoader());
    private Setting<Integer> max;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        max = ControlCoreApi.get()
                .settings()
                .register(SettingDefinition.server("homes", "max", SettingType.integer(1, 9), 3))
                .value();
        ControlCoreApi.get()
                .hub()
                .pages()
                .register(
                        "vampires",
                        0,
                        HubPage.of(CLAN, Text.of("Clan"), who -> List.of(SettingRow.of("max", "homes:max"))));
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
    }

    @Test
    void aSettingClickFromAModsPageIsRefusedWithoutTheRight() {
        PlayerInfo guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(),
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

        save(guest, "5");

        assertThat(max.get()).isEqualTo(3);
    }

    @Test
    void theSameClickFromAnAdminChangesTheSetting() {
        save(platform.players.join("Admin"), "5");

        assertThat(max.get()).isEqualTo(5);
    }

    private void save(PlayerInfo player, String value) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", CLAN)).isSuccess())
                .isTrue();
        ControlPanelContent content = platform.controlPanel.lastContent;
        HubPageTab tab = new HubPageTab(Look.SLATE, content, player.id(), host(), platform.log);
        tab.build(new UICommandBuilder(), new UIEventBuilder());

        PanelAction action = new PanelAction();
        action.name = SettingRows.SAVE;
        action.section = PanelSection.HUB_SERVER.name();
        action.id = "homes:max";
        action.value = value;
        assertThat(tab.handle(action)).isTrue();
    }

    /** A panel that shows nothing. */
    private static Host host() {
        return (Host) Proxy.newProxyInstance(
                HubSettingClickTest.class.getClassLoader(), new Class<?>[] {Host.class}, (proxy, method, args) -> {
                    Class<?> type = method.getReturnType();
                    if (type == boolean.class) {
                        return false;
                    }
                    if (type == Optional.class) {
                        return Optional.empty();
                    }
                    if (type == Set.class) {
                        return Set.of();
                    }
                    return type == String.class ? "" : null;
                });
    }

    static class RestartNoticeTest {

        private final Translator tr = TestTexts.english();

        @Test
        void aFewChangesAreListedAndManyAreCounted() {
            assertThat(SettingRowEditor.pendingText(List.of(), tr)).isEmpty();
            assertThat(SettingRowEditor.pendingText(List.of("A", "B"), tr))
                    .isEqualTo("Restart the server to apply: A, B.");
            assertThat(SettingRowEditor.pendingText(List.of("A", "B", "C", "D", "E"), tr))
                    .isEqualTo("5 changes need a restart: A, B and 3 more.");
        }
    }
}
