package net.ofatech.controlcore.domain.event;

import net.ofatech.controlcore.domain.model.PlayerInfo;

/**
 * A player pressed or let go of a mouse button, as the game reports it. Unlike a key action, this tells the
 * release too, so a mod can time how long a button was held.
 *
 * <p>The game decides when it reports this, and it may not do so in every situation (for example only while
 * the cursor is free). Subscribe and log to see what arrives on your server.
 *
 * @param player the player
 * @param button the button, as the game names it, such as {@code Left} or {@code Right}
 * @param pressed {@code true} when pressed, {@code false} when let go
 * @since API 2.6.0
 */
public record PlayerMouseButton(PlayerInfo player, String button, boolean pressed) implements DomainEvent {}
