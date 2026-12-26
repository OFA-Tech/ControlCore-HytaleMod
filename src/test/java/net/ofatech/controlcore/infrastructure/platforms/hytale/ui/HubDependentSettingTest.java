package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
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
import net.ofatech.controlcore.fakes.FakePlatform;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubDependentSettingTest {

    private static final String PAGE = "homes:page";

    interface Host extends HubPageTab.Host, SettingRowEditor.Host {}

    private final FakePlatform platform = new FakePlatform();
    private final ModRuntime runtime = new ModRuntime(platform, HubDependentSettingTest.class.getClassLoader());
    private final AtomicInteger rebuilds = new AtomicInteger();
    private Setting<Boolean> feature;
    private Setting<Integer> limit;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        var settings = ControlCoreApi.get().settings();
        feature = settings.register(SettingDefinition.server("homes", "feature", SettingType.bool(), false))
                .value();
        limit = settings.register(SettingDefinition.server("homes", "limit", SettingType.integer(1, 9), 3)
                        .enabledWhen("homes:feature"))
                .value();
        ControlCoreApi.get()
                .hub()
                .pages()
                .register(
                        "homes",
                        0,
                        HubPage.of(
                                PAGE,
                                Text.of("Homes"),
                                who -> List.of(
                                        SettingRow.of("feature", "homes:feature"),
                                        SettingRow.of("limit", "homes:limit"))));
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
    }

    @Test
    void aClickOnADisabledRowChangesNothingAndTurningTheMasterOnRedrawsThePage() {
        PlayerInfo admin = platform.players.join("Admin");
        HubPageTab tab = open(admin);

        tab.handle(action(SettingRows.SAVE, "homes:limit", "7", null));

        assertThat(limit.get())
                .as("a click that arrives for a disabled row is refused")
                .isEqualTo(3);
        assertThat(rebuilds.get()).isZero();

        tab.handle(action(SettingRows.CHECK, "homes:feature", null, true));

        assertThat(feature.get()).isTrue();
        assertThat(rebuilds.get())
                .as("the dependent row is drawn again, so it opens for editing")
                .isEqualTo(1);

        tab.handle(action(SettingRows.SAVE, "homes:limit", "7", null));

        assertThat(limit.get()).isEqualTo(7);
    }

    private HubPageTab open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", PAGE)).isSuccess())
                .isTrue();
        ControlPanelContent content = platform.controlPanel.lastContent;
        HubPageTab tab = new HubPageTab(Look.SLATE, content, player.id(), host(), platform.log);
        tab.build(new UICommandBuilder(), new UIEventBuilder());
        return tab;
    }

    private static PanelAction action(String name, String id, String value, Boolean checked) {
        PanelAction action = new PanelAction();
        action.name = name;
        action.section = PanelSection.HUB_SERVER.name();
        action.id = id;
        action.value = value;
        action.checked = checked;
        return action;
    }

    /** A panel that shows nothing and counts how often the page is drawn again. */
    private Host host() {
        return (Host) Proxy.newProxyInstance(
                HubDependentSettingTest.class.getClassLoader(), new Class<?>[] {Host.class}, (proxy, method, args) -> {
                    if (method.getName().equals("rebuild")) {
                        rebuilds.incrementAndGet();
                    }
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
}
