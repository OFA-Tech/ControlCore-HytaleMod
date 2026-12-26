package net.ofatech.controlcore.application.controlpanel;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import net.ofatech.controlcore.api.ControlPanelApi;
import net.ofatech.controlcore.application.automation.AnnouncementService;
import net.ofatech.controlcore.application.automation.AutomationService;
import net.ofatech.controlcore.application.backups.BackupService;
import net.ofatech.controlcore.application.diagnostics.DiagnosticsService;
import net.ofatech.controlcore.application.guide.GuideService;
import net.ofatech.controlcore.application.history.HistoryEditor;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.application.hub.HubSessions;
import net.ofatech.controlcore.application.hud.HudPrefs;
import net.ofatech.controlcore.application.keymaps.InputProbeCommand;
import net.ofatech.controlcore.application.keymaps.KeymapsEditor;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.PlayersService;
import net.ofatech.controlcore.application.restart.RestartService;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.DefaultsService;
import net.ofatech.controlcore.application.settings.PermissionsEditor;
import net.ofatech.controlcore.application.settings.PermittedSettingsEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.snapshot.ProfileService;
import net.ofatech.controlcore.application.snapshot.SnapshotService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.application.world.SpawnService;
import net.ofatech.controlcore.application.world.TimeService;
import net.ofatech.controlcore.application.world.WarpService;
import net.ofatech.controlcore.application.world.WeatherService;
import net.ofatech.controlcore.domain.model.ControlPanelContent;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PanelRights;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.model.settings.SettingsEditor;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.ControlPanelView;
import net.ofatech.controlcore.domain.ports.game.InputProbe;
import net.ofatech.controlcore.domain.ports.game.KeyDetections;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.ServerConfiguration;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(ControlPanelApi.class)
public final class ControlPanelService implements ControlPanelApi {

    private final ControlPanelSettings settings;
    private final Players players;
    private final ServerConfiguration server;
    private final ControlPanelView view;
    private final SettingsRegistry registry;
    private final ServerConfigEditor serverConfig;
    private final PlayersService playerAdmin;
    private final KeymapsEditor keymaps;
    private final SettingPermissionPolicy permissions;
    private final Texts texts;
    private final ModsEditor mods;
    private final PermissionsEditor permissionRules;
    private final InputProbe probe;
    private final KeyDetections keyDetection;
    private final Permissions nodes;
    private final HistoryEditor history;
    private final SnapshotService snapshots;
    private final ProfileService profiles;
    private final DiagnosticsService diagnostics;
    private final AutomationService automation;
    private final DefaultsService defaults;
    private final HudPrefs hudPrefs;
    private final MaintenanceService maintenance;
    private final AnnouncementService announcements;
    private final BackupService backups;
    private final RestartService restart;
    private final WarpService warps;
    private final SpawnService spawn;
    private final TimeService time;
    private final WeatherService weather;
    private final HubSessions sessions;

    private final ActingPlayers acting;

    public ControlPanelService(
            ControlPanelSettings settings,
            Players players,
            ServerConfiguration server,
            ControlPanelView view,
            SettingsRegistry registry,
            ServerConfigEditor serverConfig,
            PlayersService playerAdmin,
            KeymapsEditor keymaps,
            SettingPermissionPolicy permissions,
            Texts texts,
            ModsEditor mods,
            PermissionsEditor permissionRules,
            InputProbe probe,
            KeyDetections keyDetection,
            Permissions nodes,
            HistoryEditor history,
            SnapshotService snapshots,
            ProfileService profiles,
            DiagnosticsService diagnostics,
            AutomationService automation,
            DefaultsService defaults,
            HudPrefs hudPrefs,
            MaintenanceService maintenance,
            AnnouncementService announcements,
            BackupService backups,
            RestartService restart,
            WarpService warps,
            SpawnService spawn,
            TimeService time,
            WeatherService weather,
            HubSessions sessions,
            ActingPlayers acting,
            GuideService guide) {
        guide.opener(this::openGuide);
        this.time = time;
        this.weather = weather;
        this.warps = warps;
        this.spawn = spawn;
        this.acting = acting;
        this.sessions = sessions;
        this.backups = backups;
        this.restart = restart;
        this.hudPrefs = hudPrefs;
        this.maintenance = maintenance;
        this.announcements = announcements;
        this.settings = settings;
        this.defaults = defaults;
        this.players = players;
        this.server = server;
        this.view = view;
        this.registry = registry;
        this.serverConfig = serverConfig;
        this.playerAdmin = playerAdmin;
        this.keymaps = keymaps;
        this.permissions = permissions;
        this.texts = texts;
        this.mods = mods;
        this.permissionRules = permissionRules;
        this.probe = probe;
        this.keyDetection = keyDetection;
        this.nodes = nodes;
        this.history = history;
        this.snapshots = snapshots;
        this.profiles = profiles;
        this.diagnostics = diagnostics;
        this.automation = automation;
    }

    @Override
    public ControlPanelApi actingFor(PlayerId player) {
        return new ActingControlPanel(this, acting.of(player));
    }

    public boolean mayOpenAdminPanel(PlayerId player) {
        return permissions.isAdmin(player)
                || permitted(serverConfig, player).seesAny(SettingScope.SERVER)
                || permitted(registry, player).seesAny(SettingScope.SERVER)
                || playerAdmin.maySee(Optional.of(player))
                || announcements.mayManage(Optional.of(player))
                || backups.mayManage(Optional.of(player))
                || restart.mayManage(Optional.of(player))
                || maintenance.mayManage(Optional.of(player))
                || history.maySee(Optional.of(player))
                || history.mayRollBack(Optional.of(player))
                || snapshots.mayUse(Optional.of(player));
    }

    private PermittedSettingsEditor permitted(SettingsEditor editor, PlayerId player) {
        return new PermittedSettingsEditor(editor, permissions, Optional.of(player));
    }

    @Override
    public boolean isAvailable() {
        return settings.panelEnabled();
    }

    @Override
    public Result<Void> open(PlayerId player, ControlPanelRequest request) {
        return open(player, request, Optional.empty(), (pages, hub) -> Result.success(ownPage(player, pages)));
    }

    /** Opens the hub on the player's start page. */
    public Result<Void> openBestFor(PlayerId player) {
        return open(
                player,
                bestRequest(player),
                Optional.empty(),
                (pages, hub) -> Result.success(startPage(player, pages, hub)));
    }

    /**
     * Opens the Guide, on one entry or on its first page. With no chapters there is nothing to open, the same answer
     * for the screen and for the commands.
     */
    public Result<Void> openGuide(PlayerId player, Optional<String> entryId) {
        if (!sessions.showsGuide()) {
            return Result.failure(GuideService.nothing());
        }
        return open(
                player,
                bestRequest(player),
                Optional.empty(),
                entryId,
                (pages, hub) -> pages.contains(ControlPanelTab.GUIDE)
                        ? Result.success(ControlPanelTab.GUIDE)
                        : HubMenu.unknownPage(HubMenu.id(ControlPanelTab.GUIDE)));
    }

    /** Opens the hub on one page. A page the player may not see answers like one that does not exist. */
    public Result<Void> openPage(PlayerId player, String pageId) {
        return open(
                player,
                bestRequest(player),
                Optional.empty(),
                (pages, hub) ->
                        tabFor(pageId, pages, hub).map(Result::success).orElseGet(() -> HubMenu.unknownPage(pageId)));
    }

    private ControlPanelTab startPage(PlayerId player, List<ControlPanelTab> pages, HubView hub) {
        Optional<String> wanted = settings.startsOnLastPage(player)
                ? sessions.lastPage(player)
                : Optional.of(HubMenu.id(settings.startTab(player)));
        return wanted.flatMap(page -> tabFor(page, pages, hub)).orElse(pages.getFirst());
    }

    /** The tab that shows a page. A mod's page is opened in the Mod Hub. */
    private static Optional<ControlPanelTab> tabFor(String pageId, List<ControlPanelTab> pages, HubView hub) {
        Optional<ControlPanelTab> builtIn = HubMenu.tab(pageId);
        if (builtIn.isPresent()) {
            return builtIn.filter(pages::contains);
        }
        return hub.open(pageId).closed() ? Optional.empty() : Optional.of(ControlPanelTab.MOD_HUB);
    }

    // Home, Land and "last page used" are about the hub. A command for one part of it opens that part.
    private ControlPanelTab ownPage(PlayerId player, List<ControlPanelTab> pages) {
        List<ControlPanelTab> own = pages.stream()
                .filter(page -> page != ControlPanelTab.HOME
                        && page != ControlPanelTab.LAND
                        && page != ControlPanelTab.PEOPLE
                        && page != ControlPanelTab.WORLD
                        && page != ControlPanelTab.GUIDE)
                .toList();
        ControlPanelTab saved = settings.startTab(player);
        if (own.contains(saved)) {
            return saved;
        }
        return own.contains(ControlPanelTab.SERVER_CONFIGS) ? ControlPanelTab.SERVER_CONFIGS : own.getFirst();
    }

    private ControlPanelRequest bestRequest(PlayerId player) {
        return mayOpenAdminPanel(player) && settings.panelEnabled()
                ? ControlPanelRequest.ALL
                : ControlPanelRequest.PLAYER_PREFERENCES;
    }

    @Override
    public Result<Void> openForMod(PlayerId player, String mod) {
        return mods.viewedBy(Optional.of(player))
                .find(mod)
                .flatMap(entry -> entry.namespace().isEmpty()
                        ? Result.failure(Error.notFound(
                                "Mods.NoSettings",
                                Text.key(
                                                "controlcore.errors.mods.no_settings",
                                                "{name} has no settings in ControlCore.")
                                        .with("name", entry.mod().name())))
                        : open(
                                player,
                                bestRequest(player),
                                entry.namespace(),
                                (pages, hub) -> Result.success(ownPage(player, pages))));
    }

    private Result<Void> open(
            PlayerId player,
            ControlPanelRequest request,
            Optional<String> focus,
            BiFunction<List<ControlPanelTab>, HubView, Result<ControlPanelTab>> start) {
        return open(player, request, focus, Optional.empty(), start);
    }

    private Result<Void> open(
            PlayerId player,
            ControlPanelRequest request,
            Optional<String> focus,
            Optional<String> readEntry,
            BiFunction<List<ControlPanelTab>, HubView, Result<ControlPanelTab>> start) {
        if (request.isEmpty()) {
            return Result.failure(Error.validation(
                    "ControlPanel.NothingToShow",
                    Text.key(
                            "controlcore.errors.controlpanel.nothing_to_show",
                            "The request does not include any section.")));
        }
        if (request.includesAdminSections() && !settings.panelEnabled()) {
            return Result.failure(Error.unavailable(
                    "ControlPanel.Disabled",
                    Text.key(
                                    "controlcore.errors.controlpanel.disabled",
                                    "The control panel is disabled (setting {id}).")
                            .with("id", ControlPanelSettings.ENABLED_ID)));
        }
        if (players.find(player).isEmpty()) {
            return Result.failure(Error.notFound(
                    "ControlPanel.PlayerNotFound",
                    Text.key("controlcore.errors.controlpanel.player_offline", "That player is not online.")));
        }
        ControlPanelContent content = content(player, focus, readEntry);
        Result<Void> opened = start.apply(HubMenu.tabs(request, content), content.hub())
                .flatMap(page -> {
                    if (page == ControlPanelTab.HOME
                            || page == ControlPanelTab.LAND
                            || page == ControlPanelTab.PEOPLE
                            || page == ControlPanelTab.WORLD
                            || page == ControlPanelTab.GUIDE) {
                        content.hub().open(HubMenu.id(page));
                    }
                    return view.open(player, request, content, page, sessions.follow(player, content.hub()::pageId));
                });
        opened.onSuccess(nothing -> {
            keyDetection.cancel(player);
            settings.markHintDone(player);
        });
        return opened;
    }

    private boolean maySee(PlayerId player, ControlPanelTab tab) {
        return HubMenu.tabs(bestRequest(player), content(player, Optional.empty(), Optional.empty()))
                .contains(tab);
    }

    private ControlPanelContent content(PlayerId player, Optional<String> focus, Optional<String> readEntry) {
        KeymapsEditor keys = keymaps.viewedBy(player, permissions);
        return new ControlPanelContent(
                server.read(),
                permitted(serverConfig, player),
                hudPrefs.around(permitted(registry, player)),
                keys,
                keys,
                permissions.isAdmin(player),
                texts.forPlayer(Optional.of(player)),
                () -> {
                    List<Text> names = new ArrayList<>(serverConfig.pendingRestart());
                    names.addAll(mods.pendingRestart());
                    return names;
                },
                mods.viewedBy(Optional.of(player)),
                permissions.isAdmin(player)
                        ? Optional.of(permissionRules.viewedBy(
                                texts.forPlayer(Optional.of(player)), () -> permissions.isAdmin(player)))
                        : Optional.empty(),
                history.maySee(Optional.of(player)) || history.mayRollBack(Optional.of(player))
                        ? Optional.of(history.viewedBy(player, nameOf(player)))
                        : Optional.empty(),
                snapshots.mayUse(Optional.of(player))
                        ? Optional.of(snapshots.viewedBy(player, nameOf(player)))
                        : Optional.empty(),
                nodes.hasOwn(player, InputProbeCommand.PERMISSION) ? Optional.of(probe) : Optional.empty(),
                focus,
                serverConfig.worldNames(),
                playerAdmin.maySee(Optional.of(player)) ? Optional.of(playerAdmin.viewedBy(player)) : Optional.empty(),
                snapshots.mayUse(Optional.of(player))
                        ? Optional.of(profiles.viewedBy(player, nameOf(player)))
                        : Optional.empty(),
                diagnostics.maySee(Optional.of(player)) ? Optional.of(diagnostics.viewedBy(player)) : Optional.empty(),
                automation.mayManage(Optional.of(player))
                        ? players.find(player).map(automation::viewedBy)
                        : Optional.empty(),
                keyDetection.viewedBy(player),
                () -> rights(player),
                () -> permissions.isAdmin(player),
                defaults.viewedBy(player, nameOf(player)),
                maintenance.mayManage(Optional.of(player))
                        ? Optional.of(maintenance.viewedBy(player))
                        : Optional.empty(),
                announcements.mayManage(Optional.of(player))
                        ? Optional.of(announcements.viewedBy(player))
                        : Optional.empty(),
                backups.mayManage(Optional.of(player)) ? Optional.of(backups.viewedBy(player)) : Optional.empty(),
                restart.mayManage(Optional.of(player)) ? Optional.of(restart.viewedBy(player)) : Optional.empty(),
                warps.mayOpen(Optional.of(player))
                        || spawn.mayOpen(Optional.of(player))
                        || time.mayOpen(Optional.of(player))
                        || weather.mayOpen(Optional.of(player)),
                sessions.showsGuide(),
                sessions.start(
                        player,
                        tab -> maySee(player, tab),
                        permitted(registry, player),
                        texts.forPlayer(Optional.of(player)),
                        view::refresh,
                        readEntry));
    }

    private PanelRights rights(PlayerId player) {
        Optional<PlayerId> who = Optional.of(player);
        return new PanelRights(
                settings.panelEnabled(),
                permissions.isAdmin(player),
                mayOpenAdminPanel(player),
                history.maySee(who),
                history.mayRollBack(who),
                snapshots.mayUse(who),
                nodes.hasOwn(player, InputProbeCommand.PERMISSION),
                playerAdmin.maySee(who),
                diagnostics.maySee(who),
                automation.mayOpen(who));
    }

    private String nameOf(PlayerId player) {
        return players.find(player).map(info -> info.name()).orElse(player.toString());
    }
}
