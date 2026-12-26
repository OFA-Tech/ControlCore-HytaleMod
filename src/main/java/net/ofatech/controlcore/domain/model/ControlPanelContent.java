package net.ofatech.controlcore.domain.model;

import java.util.List;
import java.util.Optional;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.automation.AnnouncementsView;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.keys.CustomKeyBindEditor;
import net.ofatech.controlcore.domain.model.mods.ModsView;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.server.BackupsView;
import net.ofatech.controlcore.domain.model.server.MaintenanceView;
import net.ofatech.controlcore.domain.model.server.RestartView;
import net.ofatech.controlcore.domain.model.settings.DefaultsView;
import net.ofatech.controlcore.domain.model.settings.PermissionsView;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.snapshot.ProfilesView;
import net.ofatech.controlcore.domain.model.snapshot.SnapshotsView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.ports.game.KeyDetection;

public record ControlPanelContent(
        ServerSettings server,
        SettingsEditor serverConfig,
        SettingsEditor settings,
        SettingsEditor keymaps,
        CustomKeyBindEditor customKeyBinds,
        boolean manageKeys,
        Translator translator,
        Supplier<List<Text>> pendingRestart,
        ModsView mods,
        Optional<PermissionsView> permissions,
        Optional<HistoryView> history,
        Optional<SnapshotsView> snapshots,
        Optional<InputProbe> debug,
        Optional<String> focus,
        List<String> worlds,
        Optional<PlayersView> players,
        Optional<ProfilesView> profiles,
        Optional<DiagnosticsView> diagnostics,
        Optional<AutomationView> automation,
        KeyDetection keyDetection,
        Supplier<PanelRights> rights,
        BooleanSupplier stillAdmin,
        DefaultsView defaults,
        Optional<MaintenanceView> maintenance,
        Optional<AnnouncementsView> announcements,
        Optional<BackupsView> backups,
        Optional<RestartView> restart,
        boolean showsWorld,
        boolean showsGuide,
        HubView hub) {

    public ControlPanelContent {
        Guard.notNull(server, "server");
        Guard.notNull(serverConfig, "serverConfig");
        Guard.notNull(settings, "settings");
        Guard.notNull(keymaps, "keymaps");
        Guard.notNull(customKeyBinds, "customKeyBinds");
        Guard.notNull(translator, "translator");
        Guard.notNull(pendingRestart, "pendingRestart");
        Guard.notNull(mods, "mods");
        Guard.notNull(permissions, "permissions");
        Guard.notNull(history, "history");
        Guard.notNull(snapshots, "snapshots");
        Guard.notNull(debug, "debug");
        Guard.notNull(focus, "focus");
        worlds = List.copyOf(worlds);
        Guard.notNull(players, "players");
        Guard.notNull(profiles, "profiles");
        Guard.notNull(diagnostics, "diagnostics");
        Guard.notNull(automation, "automation");
        Guard.notNull(keyDetection, "keyDetection");
        Guard.notNull(rights, "rights");
        Guard.notNull(stillAdmin, "stillAdmin");
        Guard.notNull(defaults, "defaults");
        Guard.notNull(maintenance, "maintenance");
        Guard.notNull(announcements, "announcements");
        Guard.notNull(backups, "backups");
        Guard.notNull(restart, "restart");
        Guard.notNull(hub, "hub");
    }
}
