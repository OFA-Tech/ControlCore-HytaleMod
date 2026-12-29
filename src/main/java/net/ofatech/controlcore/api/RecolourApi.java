package net.ofatech.controlcore.api;

import net.ofatech.controlcore.domain.result.Result;

/**
 * Item icons and block or model textures in a colour the server owner chooses. Get it from
 * {@link ControlCoreApi#recolour()}. Call it while your mod is being set up: the pictures are painted when the server
 * starts, before anyone joins, and a colour the owner changes is applied at the next start.
 *
 * <p>Every picture is a PNG named by its path under {@code Common/}. A source or mask may be at most 256 x 256 pixels
 * and 64 KB. A picture that is missing or too large is logged when the server starts, and its target keeps what it had.
 *
 * @since API 2.27.0
 */
public interface RecolourApi {

    /**
     * Declares a colour the server owner can change. It is a server setting of your mod, a choice between
     * {@code default} and ControlCore's sixteen colours.
     *
     * @param name {@code yourmod:some-name}, lower case
     * @param defaultRgb the colour painted while the owner keeps {@code default}, as {@code 0xrrggbb}
     * @return nothing, or a failure: {@code Recolour.BadName}, {@code Recolour.Taken} if the name is in use,
     *     {@code Recolour.TooLate} once the pictures are painted
     */
    Result<Void> colour(String name, int defaultRgb);

    /**
     * Asks for one painted picture. The source is turned grey, repeated across the mask and multiplied by the colour of
     * each part. The mask's grey level names the part: 0 the first colour, 128 the second, 255 the third, the nearest
     * one wins. The result has the mask's size. Without a mask the whole source takes the one colour.
     *
     * @param target the picture to make: a name of your own, never one of Hytale's. Ship a placeholder under it
     * @param source the picture to paint, yours or Hytale's
     * @param mask which part each pixel belongs to, or {@code null}
     * @param colourNames declared colours, one without a mask and one to three with it
     * @return nothing, or a failure: {@code Recolour.BadFile}, {@code Recolour.BadColours},
     *     {@code Recolour.UnknownColour}, {@code Recolour.Taken} if the target is registered,
     *     {@code Recolour.TooMany} past 512 targets of all mods, {@code Recolour.TooLate}
     */
    Result<Void> register(String target, String source, String mask, String... colourNames);
}
