package net.ofatech.controlcore.application.guide;

/**
 * How many entries of a chapter a player can open now, of all it has. Opening an entry never changes it: only the last
 * entry read is kept.
 *
 * @param open entries the player can open now
 * @param all entries in the chapter
 */
public record GuideProgress(int open, int all) {}
