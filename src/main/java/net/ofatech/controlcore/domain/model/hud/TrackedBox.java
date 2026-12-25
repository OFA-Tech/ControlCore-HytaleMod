package net.ofatech.controlcore.domain.model.hud;

/** The tracked goal in the player's words. {@code progress} and {@code countdown} are empty when there is none. */
public record TrackedBox(String title, String line, String progress, double bar, String countdown) {}
