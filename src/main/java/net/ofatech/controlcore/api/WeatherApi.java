package net.ofatech.controlcore.api;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The forced weather of Hytale's worlds ({@code /weather get}, {@code /weather set <weather>}, {@code /weather
 * reset}). ControlCore keeps nothing: Hytale holds the weather in the world and its config. Changes are recorded in
 * History (kind {@code WEATHER}) with who made them, before and after, and can be rolled back from History. Changes that Hytale's
 * commands, trigger volumes or other mods make are not recorded, because Hytale has no event for them.
 *
 * <p><b>Saved weather.</b> Hytale's {@code /weather set} and {@code /weather reset} write the forced weather into the
 * world's config, so it is kept over a restart. A world may have been given weather of its own that way. {@link #set}
 * and {@link #clear} <b>replace or clear whatever is saved without asking</b>: a mod that wants to ask first reads
 * {@link Sky#saved} and asks its own user. The World tab does ask.
 *
 * <p>With {@link #actingFor}, a player needs the permission of the matching Hytale command: {@code weather get} to see,
 * {@code weather set} and {@code weather reset}; one that cannot be found or resolved refuses. Changes may be called from
 * any thread.
 *
 * @since API 2.14.0
 */
public interface WeatherApi {

    /**
     * The weather of one world.
     *
     * @param forced the weather forced on the world now, empty while it changes by itself
     * @param saved the weather saved in the world's config, empty if none. It differs from {@code forced} when
     *     something forced the weather without saving it
     */
    record Sky(String world, Optional<String> forced, Optional<String> saved) {}

    /** The same, limited to what {@code player} may do as themselves. */
    WeatherApi actingFor(PlayerId player);

    /** False when Hytale's Weather plugin, which owns {@code /weather}, is off; every call then answers so. */
    boolean available();

    /**
     * The weather of each loaded world. With {@link #actingFor} it is empty for a player who may use none of Hytale's
     * weather commands.
     */
    List<Sky> list();

    /**
     * The weather types the server knows, by the id {@code /weather set} takes, sorted. Hytale's placeholder "Unknown"
     * is not one of them. With {@link #actingFor} it is empty for a player who may use none of Hytale's weather
     * commands.
     */
    List<String> types();

    /**
     * Forces a weather on a world and saves it in the world's config, as {@code /weather set} does. This replaces any
     * weather the world had saved.
     *
     * @param world the world's name, matched without regard to case
     * @param weather one of {@link #types}, matched without regard to case. Setting what is already forced and saved
     *     changes and records nothing.
     * @return the name of the world, or why not: {@code Weather.Forbidden}, {@code Weather.PermissionUnknown}, {@code
     *     Weather.Unavailable}, {@code Weather.UnknownWorld}, {@code Weather.UnknownType}, {@code Weather.Failed}
     */
    CompletableFuture<Result<String>> set(String world, String weather);

    /**
     * Lets the weather change by itself again and clears the saved weather, as {@code /weather reset} does. Whatever
     * the world had saved is gone. Doing it when nothing is forced or saved changes and records nothing.
     *
     * @return the name of the world, or why not, as {@link #set}
     */
    CompletableFuture<Result<String>> clear(String world);
}
