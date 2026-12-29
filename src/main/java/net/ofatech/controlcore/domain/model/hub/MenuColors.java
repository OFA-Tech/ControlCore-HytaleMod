package net.ofatech.controlcore.domain.model.hub;

/**
 * The menu colours of one player, already made readable. Each is {@code #rrggbb} in lower case.
 *
 * @param panel the colour of windows and boxes
 * @param text the colour of text on a panel
 * @param accent the colour of titles and marks on a panel
 * @param onAccent the colour of text on a surface painted in the accent
 * @since 2.27.0
 */
public record MenuColors(String panel, String text, String accent, String onAccent) {}
