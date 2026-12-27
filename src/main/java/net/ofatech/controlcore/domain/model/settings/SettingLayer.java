package net.ofatech.controlcore.domain.model.settings;

/**
 * Where the value of a layered setting can come from, most specific first: the player's own value, then a value
 * for the world the player is in, then a server default for everyone, then the definition's default.
 *
 * @since API 2.23.0
 */
public enum SettingLayer {
    /** The player's own value, stored with the player's data. */
    PLAYER,
    /** A value for one world, used by every player in that world. */
    WORLD,
    /** The server default under a player setting, set by an admin. */
    SERVER,
    /** The default value of the setting's definition. */
    DEFAULT
}
