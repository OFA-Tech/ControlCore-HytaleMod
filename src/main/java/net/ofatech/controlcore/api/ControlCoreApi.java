package net.ofatech.controlcore.api;

import java.util.Optional;

/**
 * Entry point for other mods. Available once ControlCore finished {@code setup()}; declare
 * {@code OFATech:ControlCore} in your manifest {@code Dependencies} (or {@code OptionalDependencies}) so it
 * loads first.
 *
 * <pre>{@code
 * ControlCoreApi.find().ifPresent(api -> api.controlPanel().open(playerId, ControlPanelRequest.ALL));
 * }</pre>
 */
public interface ControlCoreApi {

    /** Version of this API contract (semantic versioning), for example {@code "2.0.0"}. */
    String VERSION = "2.27.0";

    /**
     * Returns the running API; use it when ControlCore is a required dependency.
     *
     * @return the running API
     * @throws IllegalStateException if the mod is not loaded or not set up yet
     */
    static ControlCoreApi get() {
        return ControlCoreApiProvider.get();
    }

    /**
     * Returns the running API if there is one; use it when ControlCore is an optional dependency.
     *
     * @return the running API, or empty if the mod is not loaded or not set up yet
     */
    static Optional<ControlCoreApi> find() {
        return ControlCoreApiProvider.find();
    }

    /**
     * Returns the API version of the running ControlCore, which may be newer than the one you compiled against.
     *
     * @return the running API's version, for example {@code "2.0.0"}
     */
    default String apiVersion() {
        return VERSION;
    }

    /**
     * The control panel: open it for a player with chosen sections.
     *
     * @return the control panel API
     */
    ControlPanelApi controlPanel();

    /**
     * ControlCore's events, for example {@link net.ofatech.controlcore.domain.event.SettingChanged}.
     *
     * @return the events API
     */
    ControlCoreEvents events();

    /**
     * The shared settings registry.
     *
     * @return the settings API
     * @since API 1.1.0
     */
    SettingsApi settings();

    /**
     * Key actions: commands and code players run with keys, rebindable per player.
     *
     * @return the key actions API
     * @since API 1.3.0
     */
    KeymapsApi keymaps();

    /**
     * Players' HUD: the game's HUD parts and mods' HUDs players turn on and off.
     *
     * @return the HUD API
     * @since API 2.0.0
     */
    HudApi huds();

    /**
     * Chat messages and on-screen titles.
     *
     * @return the notifications API
     * @since API 2.1.0
     */
    NotificationsApi notifications();

    /**
     * Running code later, repeatedly or daily.
     *
     * @return the scheduler API
     * @since API 2.1.0
     */
    SchedulerApi scheduler();

    /**
     * Players' first join, last seen and playtime.
     *
     * @return the sessions API
     * @since API 2.1.0
     */
    SessionsApi sessions();

    /**
     * Actions and triggers for automation rules.
     *
     * @return the actions API
     * @since API 2.1.0
     */
    ActionsApi actions();

    /**
     * Admins' rules for who may see and change settings.
     *
     * @return the permissions API
     * @since API 2.4.0
     */
    PermissionsApi permissions();

    /**
     * The server's mods: details, dependencies and turning them on or off.
     *
     * @return the mods API
     * @since API 2.4.0
     */
    ModsApi mods();

    /**
     * The change history: listing, rolling back and clearing changes.
     *
     * @return the history API
     * @since API 2.4.0
     */
    HistoryApi history();

    /**
     * Snapshots of the server's settings.
     *
     * @return the snapshots API
     * @since API 2.4.0
     */
    SnapshotsApi snapshots();

    /**
     * Server-wide short names for commands.
     *
     * @return the aliases API
     * @since API 2.27.0
     */
    AliasesApi aliases();

    /**
     * Profiles: snapshots to switch between, and the built-in presets.
     *
     * @return the profiles API
     * @since API 2.4.0
     */
    ProfilesApi profiles();

    /**
     * The server's health and diagnostics reports.
     *
     * @return the health API
     * @since API 2.4.0
     */
    HealthApi health();

    /**
     * Automation rules.
     *
     * @return the rules API
     * @since API 2.4.0
     */
    RulesApi rules();

    /**
     * Player management: moderation, whitelist, operators and groups.
     *
     * @return the players API
     * @since API 2.4.0
     */
    PlayersApi players();

    /**
     * Restoring defaults for a whole section.
     *
     * @return the defaults API
     * @since API 2.4.0
     */
    DefaultsApi defaults();

    /**
     * The server as a whole: maintenance mode and restarts.
     *
     * @return the server API
     * @since API 2.5.0
     */
    ServerApi server();

    /**
     * Rotating announcements.
     *
     * @return the announcements API
     * @since API 2.5.0
     */
    AnnouncementsApi announcements();

    /**
     * Backups of the universe and restoring one at the next start.
     *
     * @return the backups API
     * @since API 2.5.0
     */
    BackupsApi backups();

    /**
     * A small text store per player for other mods.
     *
     * @return the player data API
     * @since API 2.6.0
     */
    PlayerDataApi playerData();

    /**
     * Saves with a version number that are upgraded safely.
     *
     * @return the saves API
     * @since API 2.7.0
     */
    SavesApi saves();

    /**
     * Tables several mods add to, with one rule for two mods adding the same id.
     *
     * @return the clashes API
     * @since API 2.7.0
     */
    ClashesApi clashes();

    /**
     * Optional extras between mods that switch themselves off when they fail, and the services mods offer each other.
     *
     * @return the links API
     * @since API 2.7.0
     */
    LinksApi links();

    /**
     * The hub that every player can open: which page a player has open, and opening one for them.
     *
     * @return the hub API
     * @since API 2.8.0
     */
    HubApi hub();

    /**
     * The looks of ControlCore's pages: adding one, and which one each player has.
     *
     * @return the themes API
     * @since API 2.8.0
     */
    ThemesApi themes();

    /**
     * Land claims: who may build and use blocks where.
     *
     * @return the claims API
     * @since API 2.10.0
     */
    ClaimsApi claims();

    /**
     * Private messages and ignore lists.
     *
     * @since API 2.11.0
     */
    MessagesApi messages();

    /**
     * Frequencies that machines of any mod can share.
     *
     * @return the frequencies API
     * @since API 2.10.0
     */
    FrequenciesApi frequencies();

    /**
     * Slowdown protection.
     *
     * @return the slowdown API
     * @since API 2.11.0
     */
    SlowdownApi slowdown();

    /**
     * Looks for unknown keys and wrong values in the settings files.
     *
     * @since API 2.12.0
     */
    SettingsCheckApi settingsCheck();

    /**
     * Block changes by machines, powers and weather, with the claims and other mods asked first.
     *
     * @return the block changes API
     * @since API 2.10.0
     */
    BlockChangesApi blockChanges();

    /** Teleport requests between players. */
    TeleportRequestsApi teleportRequests();

    /**
     * Hytale's own warps, spawn, time and weather.
     *
     * @return the world API
     * @since API 2.14.0
     */
    WorldApi world();

    /**
     * "May this player act?": mods stop a player from using land through trust, running commands, travelling and
     * sending messages.
     *
     * @return the player acts API
     * @since API 2.14.0
     */
    PlayerActsApi playerActs();

    /**
     * The Guide: chapters that mods add and players read in the hub.
     *
     * @return the Guide API
     * @since API 2.16.0
     */
    GuideApi guide();

    /**
     * Pictures of players for a mod's own page or HUD.
     *
     * @since API 2.27.0
     */
    AvatarApi avatars();

    /**
     * Item icons and textures in a colour the server owner chooses.
     *
     * @since API 2.27.0
     */
    RecolourApi recolour();

    /**
     * Speed and jump of players: the admin's value and the factors mods put on top of it.
     *
     * @return the player movement API
     * @since API 2.19.0
     */
    PlayerMovementApi playerMovement();

    /**
     * Staff notes about players and erasing a player's moderation data.
     *
     * @since API 2.20.0
     */
    ModerationApi moderation();
}
