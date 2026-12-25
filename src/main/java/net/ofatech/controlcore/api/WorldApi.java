package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Hytale's own warps, spawn, time and weather, with the rights and the History of the World tab. ControlCore keeps
 * nothing of its own: Hytale holds the data and decides who may.
 *
 * <p>Only {@link #warps()} and {@link #spawn()} are here so far.
 *
 * @since API 2.14.0
 */
public interface WorldApi {

    /** The same, limited to what {@code player} may do as themselves. */
    WorldApi actingFor(PlayerId player);

    /** Hytale's warps ({@code /warp}). */
    WarpsApi warps();

    /** The spawn of Hytale's worlds ({@code /spawn}). */
    SpawnApi spawn();
}
