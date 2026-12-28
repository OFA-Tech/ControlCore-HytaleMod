package net.ofatech.controlcore.application.settings;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Optional;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HistoryEditor;
import net.ofatech.controlcore.application.history.HistoryModule;
import net.ofatech.controlcore.domain.event.SettingLayerChanged;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingLayer;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.ports.command.CommandSender;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakeChangeLogStore;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.FakeSettingPermissionStore;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

class LayeredSettingsHistoryTest {

    private static final SettingId SHOW_HINTS = SettingId.of("homes:show-hints");
    private static final String NETHER = "nether";
    private static final String THE_END = "the_end";

    private final RecordingLog log = new RecordingLog();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final FakeSettingStore store = new FakeSettingStore();
    private final FakePlayerData playerData = new FakePlayerData();
    private final FakeSettingLayers layers = new FakeSettingLayers();
    private final FakePlayerContext worlds = new FakePlayerContext();
    private final FakePlayers players = new FakePlayers();
    private final SettingsRegistry registry =
            new SettingsRegistry(store, playerData, bus, bus, log, new ModNames(), worlds, players, layers);
    private final FakeClock clock = new FakeClock();
    private final ChangeHistory history = new ChangeHistory(new FakeChangeLogStore(), clock, bus, log);
    private final FakeSettingPermissionStore permissionStore = new FakeSettingPermissionStore();
    private final Permissions permissions = testPermissions();
    private final SettingPermissionPolicy policy =
            new SettingPermissionPolicy(permissionStore, permissions, registry, ChangeRecorder.NONE);
    private final HistoryEditor editor = new HistoryEditor(
            history,
            registry,
            null,
            null,
            policy,
            null,
            permissions,
            texts(),
            null,
            null,
            clock,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null,
            null);

    {
        // Mirrors HistoryModule.start: every world/server layer change is recorded in History.
        registry.onLayerChange(change -> HistoryModule.recordLayerChange(history, change));

        registry.register(SettingDefinition.player(SHOW_HINTS.namespace(), SHOW_HINTS.key(), SettingType.bool(), true)
                        .layered())
                .value();
    }

    private PlayerInfo aliceInfo = players.join("alice");
    private final PlayerId alice = aliceInfo.id();
    private PlayerInfo admin2Info = players.join("admin2");
    private final PlayerId admin2 = admin2Info.id();
    private PlayerInfo bobInfo = players.join("bob");
    private final PlayerId bob = bobInfo.id();

    private Permissions testPermissions() {
        return new Permissions() {
            @Override
            public boolean has(PlayerId player, String node) {
                return alice.equals(player)
                        || admin2.equals(player)
                        || bob.equals(player) && "homes.editor".equals(node);
            }
        };
    }

    private net.ofatech.controlcore.application.text.Texts texts() {
        return net.ofatech.controlcore.fakes.TestTexts.of(registry, players);
    }

    private void asAdmin(PlayerId admin, PlayerInfo adminInfo, Runnable work) {
        net.ofatech.controlcore.application.history.ChangeContext.fromCommand(CommandSender.of(adminInfo), () -> {
            work.run();
            return null;
        });
    }

    private void asConsole(Runnable work) {
        net.ofatech.controlcore.application.history.ChangeContext.fromCommand(CommandSender.console("Console"), () -> {
            work.run();
            return null;
        });
    }

    private long lastLayerEntry() {
        return history.newestFirst().stream()
                .filter(record -> record.kind() == ChangeRecord.Kind.LAYER)
                .findFirst()
                .map(ChangeRecord::id)
                .orElseThrow();
    }

    private ChangeRecord layerEntry(long id) {
        return history.newestFirst().stream()
                .filter(record -> record.id() == id)
                .findFirst()
                .orElseThrow();
    }

    private String serverTarget() {
        return SHOW_HINTS + "\u001f" + SettingLayer.SERVER;
    }

    private String worldTarget(String world) {
        return SHOW_HINTS + "\u001f" + SettingLayer.WORLD + "\u001f" + world;
    }

    @Test
    void settingTheServerDefaultRecordsALayerEntryWithTheAdmin() {
        worlds.world(alice, NETHER);
        players.join("alice");

        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeServerDefault(SHOW_HINTS, "false").value());

        ChangeRecord entry = layerEntry(lastLayerEntry());
        assertThat(entry.kind()).isEqualTo(ChangeRecord.Kind.LAYER);
        assertThat(entry.target()).isEqualTo(serverTarget());
        assertThat(entry.oldValue()).isEqualTo("");
        assertThat(entry.newValue()).isEqualTo("false");
        assertThat(entry.actor().player()).contains(alice);
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).contains("false");
    }

    @Test
    void resettingTheServerDefaultRecordsTheOldValueAndRemovesIt() {
        asConsole(() -> registry.writeServerDefault(SHOW_HINTS, "false").value());
        players.join("alice");
        worlds.world(alice, NETHER);

        asAdmin(alice, aliceInfo, () -> registry.resetServerDefault(SHOW_HINTS).value());

        ChangeRecord entry = layerEntry(lastLayerEntry());
        assertThat(entry.target()).isEqualTo(serverTarget());
        assertThat(entry.oldValue()).isEqualTo("false");
        assertThat(entry.newValue()).isEqualTo("");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void settingAWorldValueRecordsTheWorldAndRestoringRollsItBack() {
        worlds.world(alice, NETHER);
        players.join("alice");

        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeWorld(SHOW_HINTS, NETHER, "false").value());

        ChangeRecord set = layerEntry(lastLayerEntry());
        assertThat(set.target()).isEqualTo(worldTarget(NETHER));
        assertThat(set.oldValue()).isEqualTo("");
        assertThat(set.newValue()).isEqualTo("false");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");

        editor.rollbackLater(set.id(), Optional.of(alice), Actor.player(alice, "alice"), texts().forServer())
                .join();

        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
        ChangeRecord undo = layerEntry(lastLayerEntry());
        assertThat(undo.target()).isEqualTo(worldTarget(NETHER));
        assertThat(undo.oldValue()).isEqualTo("false");
        assertThat(undo.newValue()).isEqualTo("");
        assertThat(undo.actor().player()).contains(alice);
    }

    @Test
    void resettingAWorldValueThatHadNoValueRestoresToEmptyOnRollback() {
        worlds.world(alice, NETHER);
        players.join("alice");

        // World had no value: setting it then rolling back removes it again.
        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeWorld(SHOW_HINTS, NETHER, "true").value());
        ChangeRecord set = layerEntry(lastLayerEntry());
        assertThat(set.oldValue()).isEqualTo("");

        editor.rollbackLater(set.id(), Optional.of(alice), Actor.player(alice, "alice"), texts().forServer())
                .join();

        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
        ChangeRecord undo = layerEntry(lastLayerEntry());
        assertThat(undo.oldValue()).isEqualTo("true");
        assertThat(undo.newValue()).isEqualTo("");
    }

    @Test
    void twoAdminsEachGetTheirOwnEntryAndOldValue() {
        worlds.world(alice, NETHER);
        worlds.world(admin2, THE_END);
        players.join("alice");
        players.join("admin2");

        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeWorld(SHOW_HINTS, NETHER, "false").value());
        asAdmin(
                admin2,
                admin2Info,
                () -> registry.writeWorld(SHOW_HINTS, THE_END, "true").value());

        java.util.List<ChangeRecord> entries = history.newestFirst().stream()
                .filter(record -> record.kind() == ChangeRecord.Kind.LAYER)
                .toList();
        assertThat(entries).hasSize(2);
        assertThat(entries.get(0).actor().player()).contains(admin2);
        assertThat(entries.get(0).newValue()).isEqualTo("true");
        assertThat(entries.get(0).target()).isEqualTo(worldTarget(THE_END));
        assertThat(entries.get(1).actor().player()).contains(alice);
        assertThat(entries.get(1).newValue()).isEqualTo("false");
        assertThat(entries.get(1).target()).isEqualTo(worldTarget(NETHER));
    }

    @Test
    void aNonAdminCannotRollbackALayerChange() {
        worlds.world(alice, NETHER);
        players.join("alice");
        players.join("bob");

        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeServerDefault(SHOW_HINTS, "false").value());
        ChangeRecord set = layerEntry(lastLayerEntry());

        Result<String> refused = editor.rollbackLater(
                        set.id(), Optional.of(bob), Actor.player(bob, "bob"), texts().forServer())
                .join();

        assertThat(refused.isFailure()).isTrue();
        assertThat(refused.error().code()).isEqualTo("History.Forbidden");
        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).contains("false");
    }

    @Test
    void anEditRightWithoutAdminStillCannotRollbackLayers() {
        var editorRight = SettingDefinition.player("homes", "editor-right", SettingType.bool(), true)
                .layered()
                .editPermission("homes.editor");
        registry.register(editorRight).value();
        SettingId editorId = SettingId.of("homes:editor-right");
        worlds.world(alice, NETHER);
        players.join("alice");
        players.join("bob");

        asAdmin(
                alice,
                aliceInfo,
                () -> registry.writeServerDefault(editorId, "false").value());
        ChangeRecord set = layerEntry(lastLayerEntry());

        // bob holds the setting's edit permission but is not an admin: rollback is refused.
        Result<String> refused = editor.rollbackLater(
                        set.id(), Optional.of(bob), Actor.player(bob, "bob"), texts().forServer())
                .join();

        assertThat(refused.isFailure()).isTrue();
        assertThat(refused.error().code()).isEqualTo("History.Forbidden");
        assertThat(layers.get(editorId, SettingLayer.SERVER, null)).contains("false");
    }

    @Test
    void theConsoleCanSetAndRollbackAServerDefault() {
        asConsole(() -> registry.writeServerDefault(SHOW_HINTS, "true").value());

        ChangeRecord set = layerEntry(lastLayerEntry());
        assertThat(set.actor().player()).isEmpty();
        assertThat(set.newValue()).isEqualTo("true");

        editor.rollbackLater(set.id(), Optional.empty(), Actor.console("Console"), texts().forServer())
                .join();

        assertThat(layers.get(SHOW_HINTS, SettingLayer.SERVER, null)).isEmpty();
    }

    @Test
    void playerLayerChangesDoNotProduceHistoryEntries() {
        worlds.world(alice, NETHER);
        players.join("alice");

        net.ofatech.controlcore.application.history.ChangeContext.fromCommand(CommandSender.of(aliceInfo), () -> {
            registry.write(SHOW_HINTS, Optional.of(alice), "false");
            return null;
        });

        assertThat(history.newestFirst().stream()
                        .filter(record -> record.kind() == ChangeRecord.Kind.LAYER)
                        .count())
                .isZero();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).isEmpty();
    }

    @Test
    void aSnapshotRestoreLeavesNoSeparateLayerEntry() {
        worlds.world(alice, NETHER);
        players.join("alice");

        ChangeContext.restoringSnapshot(Actor.console("Console"), () -> {
            registry.writeWorld(SHOW_HINTS, NETHER, "false");
            return null;
        });

        assertThat(history.newestFirst().stream()
                        .filter(record -> record.kind() == ChangeRecord.Kind.LAYER)
                        .count())
                .isZero();
        assertThat(layers.get(SHOW_HINTS, SettingLayer.WORLD, NETHER)).contains("false");
    }

    @ParameterizedTest
    @EnumSource(
            value = SettingLayer.class,
            names = {"WORLD", "SERVER"})
    void absentAndEmptyTransitionsArePublishedRecordedShownAndUndoable(SettingLayer layer) {
        SettingId id = SettingId.of("homes:empty");
        registry.register(SettingDefinition.player("homes", "empty", SettingType.text(30), "usual")
                        .layered())
                .value();
        var events = new java.util.ArrayList<SettingLayerChanged>();
        registry.onLayerChange(events::add);
        String world = layer == SettingLayer.WORLD ? NETHER : null;
        var tr = texts().forServer();
        asConsole(() -> {
            if (world == null) {
                registry.writeServerDefault(id, "").value();
            } else {
                registry.writeWorld(id, world, "").value();
            }
        });
        assertThat(events).hasSize(1);
        assertThat(events.getFirst().oldPresent()).isFalse();
        assertThat(events.getFirst().newPresent()).isTrue();
        switch (events.getFirst()) {
            case SettingLayerChanged(
                    var eventId,
                    var eventLayer,
                    var eventWorld,
                    var eventPlayer,
                    var oldValue,
                    var newValue,
                    var oldPresent,
                    var newPresent) -> {
                assertThat(eventId).isEqualTo(id);
                assertThat(eventLayer).isEqualTo(layer);
                assertThat(eventWorld).isEqualTo(Optional.ofNullable(world));
                assertThat(eventPlayer).isEmpty();
                assertThat(oldValue).isEmpty();
                assertThat(newValue).isEmpty();
            }
        }
        ChangeRecord set = layerEntry(lastLayerEntry());
        assertThat(editor.shown(set.kind(), set.target(), set.oldValue(), tr)).isEqualTo("Not set");
        assertThat(editor.shown(set.kind(), set.target(), set.newValue(), tr)).isEqualTo("(empty)");

        Actor console = Actor.console("Console");
        editor.rollbackLater(set.id(), Optional.empty(), console, tr).join().value();
        assertThat(layers.get(id, layer, world)).isEmpty();
        assertThat(events).hasSize(2);
        assertThat(events.getLast().oldPresent()).isTrue();
        assertThat(events.getLast().newPresent()).isFalse();
        ChangeRecord removed = layerEntry(lastLayerEntry());
        assertThat(removed.id()).isNotEqualTo(set.id());
        assertThat(editor.shown(removed.kind(), removed.target(), removed.oldValue(), tr))
                .isEqualTo("(empty)");
        assertThat(editor.shown(removed.kind(), removed.target(), removed.newValue(), tr))
                .isEqualTo("Not set");

        editor.rollbackLater(removed.id(), Optional.empty(), console, tr).join().value();
        assertThat(layers.get(id, layer, world)).contains("");
        assertThat(events).hasSize(3);
    }
}
