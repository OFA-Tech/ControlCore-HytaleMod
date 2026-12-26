package net.ofatech.controlcore.api;

/**
 * What a {@link PlayerGuard} can stop a player from doing. Each one is answered on its own.
 *
 * @since API 2.14.0
 */
public enum PlayerAct {

    /** Using land through trust: the trust list of a claim and {@link ClaimFriends}. Own claims are never affected. */
    CLAIM_TRUST,

    /** Running commands. Only the commands the guard names as a way out, and the admins' list, still work. */
    COMMAND,

    /** ControlCore's warps, spawn and teleport requests. */
    TRAVEL,

    /** ControlCore's private messages. */
    MESSAGE
}
