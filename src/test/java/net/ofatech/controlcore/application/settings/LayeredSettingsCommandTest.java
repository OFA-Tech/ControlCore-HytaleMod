package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeCommandRegistrar;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingPermissionStore;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class LayeredSettingsCommandTest {

    private static final SettingId SHOW_HINTS = SettingId.of("homes:show-hints");
    private static final SettingId LAYER_LIMIT = SettingId.of("homes:layer-limit");
    private static final SettingId SERVER_LIMIT = SettingId.of("homes:server-limit");

    private final RecordingLog log = new RecordingLog();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final FakeSettingStore store = new FakeSettingStore();
    private final FakePlayerData playerData = new FakePlayerData();
    private final FakeSettingLayers layers = new FakeSettingLayers();
    private final FakePlayerContext worlds = new FakePlayerContext();
    private final FakePlayers players = new FakePlayers();
    private final SettingsRegistry registry =
            new SettingsRegistry(store, playerData, bus, bus, log, new ModNames(), worlds, players, layers);
    private final FakeCommandRegistrar commands = new FakeCommandRegistrar();
    private final Set<PlayerId> admins = new HashSet<>();
    private final SettingPermissionPolicy permissions = new SettingPermissionPolicy(
            new FakeSettingPermissionStore(), testPermissions(), registry, ChangeRecorder.NONE);

    {
        registerCommand(new SetWorldSettingCommand(registry, permissions, texts(), log));
        registerCommand(new ResetWorldSettingCommand(registry, permissions, texts(), log));
        registerCommand(new SetServerDefaultCommand(registry, permissions, texts(), log));
        registerCommand(new ResetServerDefaultCommand(registry, permissions, texts(), log));
    }

    private void registerCommand(ModCommand command) {
        commands.register(command.spec(), command::execute);
    }

    private PlayerInfo aliceInfo = players.join("alice");
    private final PlayerId alice = aliceInfo.id();
    private PlayerInfo bobInfo = players.join("bob");
    private final PlayerId bob = bobInfo.id();
    private static final String NETHER = "nether";

    {
        admins.add(alice);
    }

    private net.ofatech.controlcore.domain.model.settings.SettingDefinition<Boolean> showHints() {
        return net.ofatech.controlcore.domain.model.settings.SettingDefinition.player(
                        SHOW_HINTS.namespace(), SHOW_HINTS.key(), SettingType.bool(), true)
                .layered();
    }

    private net.ofatech.controlcore.domain.model.settings.SettingDefinition<Integer> layerLimit() {
        return net.ofatech.controlcore.domain.model.settings.SettingDefinition.player(
                        LAYER_LIMIT.namespace(), LAYER_LIMIT.key(), SettingType.integer(1, 10), 3)
                .layered();
    }

    private net.ofatech.controlcore.domain.model.settings.SettingDefinition<Integer> serverLimit() {
        return net.ofatech.controlcore.domain.model.settings.SettingDefinition.server(
                SERVER_LIMIT.namespace(), SERVER_LIMIT.key(), SettingType.integer(1, 10), 3);
    }

    private Permissions testPermissions() {
        return new Permissions() {
            @Override
            public boolean has(PlayerId player, String node) {
                return admins.contains(player) || "homes.editor".equals(node) && bob.equals(player);
            }
        };
    }

    private Texts texts() {
        return net.ofatech.controlcore.fakes.TestTexts.of(registry, players);
    }

    private Result<Reply> run(String name, PlayerId sender, Map<String, Object> args) {
        return commands.run(name, players.find(sender).orElseThrow(), args);
    }

    private Result<Reply> runAsConsole(String name, Map<String, Object> args) {
        return commands.runAsConsole(name, args);
    }

    private void registerLayered() {
        registry.register(showHints()).value();
        registry.register(layerLimit()).value();
        registry.register(serverLimit()).value();
    }

    @Test
    void consoleCanSetAWorldDefault() {
        registerLayered();

        Result<Reply> result =
                runAsConsole("cc-set-world", map("id", "homes:show-hints", "world", NETHER, "value", "false"));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
    }

    @Test
    void anAdminPlayerCanSetAWorldDefault() {
        registerLayered();

        Result<Reply> result =
                run("cc-set-world", alice, map("id", "homes:show-hints", "world", NETHER, "value", "false"));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
    }

    @Test
    void aPlayerWithoutTheRightCannotSetAWorldDefault() {
        registerLayered();

        Result<Reply> result =
                run("cc-set-world", bob, map("id", "homes:show-hints", "world", NETHER, "value", "false"));

        assertThat(result.isFailure()).isTrue();
        assertThat(result.error().code()).isEqualTo("Settings.Forbidden");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
    }

    @Test
    void anEditRightWithoutAdminStillCannotChangeLayers() {
        var editorRight = SettingDefinition.player("homes", "editor-right", SettingType.bool(), true)
                .layered()
                .editPermission("homes.editor");
        registry.register(editorRight).value();
        SettingId editorId = SettingId.of("homes:editor-right");

        // bob holds the setting's edit permission but is not an admin: every layer change is refused.
        assertThat(run("cc-set-world", bob, map("id", "homes:editor-right", "world", NETHER, "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(run("cc-reset-world", bob, map("id", "homes:editor-right", "world", NETHER))
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(run("cc-set-server-default", bob, map("id", "homes:editor-right", "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(run("cc-reset-server-default", bob, map("id", "homes:editor-right"))
                        .error()
                        .code())
                .isEqualTo("Settings.Forbidden");
        assertThat(layers.get(editorId, SettingLayer.WORLD, NETHER)).isEmpty();
        assertThat(layers.get(editorId, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void consoleCanSetTheServerDefault() {
        registerLayered();

        Result<Reply> result = runAsConsole("cc-set-server-default", map("id", "homes:show-hints", "value", "false"));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).contains("false");
    }

    @Test
    void aPlayerWithoutTheRightCannotSetTheServerDefault() {
        registerLayered();

        Result<Reply> result = run("cc-set-server-default", bob, map("id", "homes:show-hints", "value", "false"));

        assertThat(result.isFailure()).isTrue();
        assertThat(result.error().code()).isEqualTo("Settings.Forbidden");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void consoleCanResetAWorldDefault() {
        registerLayered();
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");

        Result<Reply> result = runAsConsole("cc-reset-world", map("id", "homes:show-hints", "world", NETHER));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
    }

    @Test
    void consoleCanResetTheServerDefault() {
        registerLayered();
        layers.put(SHOW_HINTS, SettingLayer.SERVER, null, "false");

        Result<Reply> result = runAsConsole("cc-reset-server-default", map("id", "homes:show-hints"));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void aNonLayeredSettingRefusesLayerCommands() {
        registerLayered();

        assertThat(runAsConsole("cc-set-world", map("id", "homes:server-limit", "world", NETHER, "value", "7"))
                        .error()
                        .code())
                .isEqualTo("Settings.NotLayered");
        assertThat(runAsConsole("cc-set-server-default", map("id", "homes:server-limit", "value", "7"))
                        .error()
                        .code())
                .isEqualTo("Settings.NotLayered");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void aNonLayeredPlayerSettingRefusesLayerCommands() {
        var plain = SettingDefinition.player("homes", "plain", SettingType.bool(), true);
        registry.register(plain).value();
        SettingId plainId = SettingId.of("homes:plain");

        assertThat(runAsConsole("cc-set-world", map("id", "homes:plain", "world", NETHER, "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.NotLayered");
        assertThat(runAsConsole("cc-set-server-default", map("id", "homes:plain", "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.NotLayered");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void blankWorldNameIsRefused() {
        registerLayered();

        assertThat(runAsConsole("cc-set-world", map("id", "homes:show-hints", "world", "", "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.BlankWorld");
        assertThat(runAsConsole("cc-reset-world", map("id", "homes:show-hints", "world", "  "))
                        .error()
                        .code())
                .isEqualTo("Settings.BlankWorld");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void anOutOfRangeWorldValueIsRefused() {
        registerLayered();

        Result<Reply> result =
                runAsConsole("cc-set-world", map("id", "homes:layer-limit", "world", NETHER, "value", "99"));

        assertThat(result.isFailure()).isTrue();
        assertThat(result.error().code()).isEqualTo("Settings.InvalidValue");
        assertThat(layers.get(LAYER_LIMIT, SettingLayer.WORLD, NETHER)).isEmpty();
    }

    @Test
    void anOutOfRangeServerDefaultIsRefused() {
        registerLayered();

        Result<Reply> result = runAsConsole("cc-set-server-default", map("id", "homes:layer-limit", "value", "-1"));

        assertThat(result.isFailure()).isTrue();
        assertThat(result.error().code()).isEqualTo("Settings.InvalidValue");
        assertThat(layers.get(LAYER_LIMIT, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void aDisabledSettingRefusesLayerCommands() {
        var switchOff = SettingDefinition.server("homes", "switch", SettingType.bool(), false);
        var dependent = SettingDefinition.player("homes", "dependent", SettingType.bool(), true)
                .layered()
                .enabledWhen("homes:switch");
        registry.register(switchOff).value();
        registry.register(dependent).value();
        SettingId dependentId = SettingId.of("homes:dependent");

        assertThat(runAsConsole("cc-set-world", map("id", "homes:dependent", "world", NETHER, "value", "true"))
                        .error()
                        .code())
                .isEqualTo("Settings.Disabled");
        assertThat(runAsConsole("cc-set-server-default", map("id", "homes:dependent", "value", "true"))
                        .error()
                        .code())
                .isEqualTo("Settings.Disabled");
        assertThat(layers.values).isEmpty();
    }

    @Test
    void anUnknownSettingIsRefused() {
        registerLayered();

        assertThat(runAsConsole("cc-set-world", map("id", "homes:missing", "world", NETHER, "value", "false"))
                        .error()
                        .code())
                .isEqualTo("Settings.UnknownSetting");
        assertThat(runAsConsole("cc-reset-server-default", map("id", "homes:missing"))
                        .error()
                        .code())
                .isEqualTo("Settings.UnknownSetting");
    }

    @Test
    void settingTheServerDefaultChangesTheEffectiveValueAndGoesToHistory() {
        registerLayered();
        worlds.world(alice, NETHER);
        players.join("alice");
        java.util.List<net.ofatech.controlcore.domain.event.SettingChanged> published = new java.util.ArrayList<>();
        bus.subscribe(net.ofatech.controlcore.domain.event.SettingChanged.class, published::add);

        runAsConsole("cc-set-server-default", map("id", "homes:show-hints", "value", "false"));

        assertThat(registry.read(SHOW_HINTS, Optional.of(alice)).value().value())
                .isEqualTo("false");
        assertThat(published).anyMatch(change -> change.id().equals(SHOW_HINTS));
    }

    @Test
    void readingALayeredSettingShowsItsSourceLayer() {
        registerLayered();
        worlds.world(alice, NETHER);
        layers.put(SHOW_HINTS, SettingLayer.WORLD, NETHER, "false");

        assertThat(registry.source(SHOW_HINTS, Optional.of(alice)))
                .hasValueSatisfying(read -> assertThat(read.layer()).isEqualTo(SettingLayer.WORLD));
    }

    @Test
    void aWorldNameWithSpacesIsStoredAndListed() {
        registerLayered();

        Result<Reply> result =
                runAsConsole("cc-set-world", map("id", "homes:show-hints", "world", "the nether", "value", "false"));

        assertThat(result.isSuccess()).isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, "the nether")).contains("false");
    }

    @Test
    void aFailedSaveLeavesNoChange() {
        registerLayered();

        layers.copyFails = true;
        Result<Reply> failed =
                runAsConsole("cc-set-world", map("id", "homes:show-hints", "world", NETHER, "value", "false"));
        assertThat(failed.isFailure()).isTrue();
        assertThat(failed.error().code()).isEqualTo("Storage.NotSaved");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
        layers.copyFails = false;

        layers.flushFails = true;
        failed = runAsConsole("cc-reset-server-default", map("id", "homes:show-hints"));
        assertThat(failed.isFailure()).isTrue();
        assertThat(failed.error().code()).isEqualTo("Storage.NotSaved");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
        layers.flushFails = false;
    }

    @Test
    void aStaleScreenLosesTheRightAfterItWasOpened() {
        registerLayered();
        worlds.world(alice, NETHER);
        players.join("alice");

        // The screen was opened while alice was an admin: the first set succeeds.
        assertThat(run("cc-set-world", alice, map("id", "homes:show-hints", "world", NETHER, "value", "false"))
                        .isSuccess())
                .isTrue();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");

        // The right is removed while the page stays open: the next press is refused.
        admins.remove(alice);
        Result<Reply> refused =
                run("cc-set-world", alice, map("id", "homes:show-hints", "world", NETHER, "value", "true"));
        assertThat(refused.isFailure()).isTrue();
        assertThat(refused.error().code()).isEqualTo("Settings.Forbidden");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
        admins.add(alice);
    }

    private static Map<String, Object> map(Object... pairs) {
        Map<String, Object> args = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            args.put(pairs[i].toString(), pairs[i + 1]);
        }
        return args;
    }
}
