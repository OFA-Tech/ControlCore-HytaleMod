package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

/**
 * Hytale's own warps, spawn, time and weather, with the rights and the History of the World tab. ControlCore keeps
 * nothing of its own: Hytale holds the data and decides who may.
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

    /** The game time of Hytale's worlds ({@code /time}). */
    TimeApi time();

    /** The forced weather of Hytale's worlds ({@code /weather}). */
    WeatherApi weather();

    /**
     * Says that a mod keeps the time of a world, such as a mod that sets the time and the pause of a world itself on
     * its own turn. While it is declared, and while the mod is running, the World tab names the mod and greys out its
     * Time buttons, and {@link TimeApi#set} and {@link TimeApi#setPaused} are refused for that world with
     * {@code Time.Kept}. Nothing else changes: without a declaration nothing is refused.
     *
     * <p>A mod that is unloaded stops counting, with no close needed. Several mods may keep the same world, and a mod that
     * declares the same world again replaces its own earlier declaration. Closing an older handle leaves a newer
     * declaration of the same mod and world in place. The world's name is matched without regard to case, and the
     * world need not be loaded yet. A mod id is trusted as given, as with every other call that takes one. Nothing is
     * kept over a restart: declare again when the mod starts.
     *
     * <p>With {@link #actingFor}, only an admin declares; for anybody else the handle does nothing.
     *
     * @param modId the mod that keeps the time, such as {@code group:name}
     * @param world the world's name
     * @return close it when the mod stops keeping the time
     * @throws net.ofatech.controlcore.domain.guard.DomainException if the mod id or the world is blank
     */
    Subscription keepsTime(String modId, String world);
}
