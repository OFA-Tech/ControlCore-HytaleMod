package net.ofatech.controlcore.domain.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/** The colours a server owner can pick for recoloured pictures, lightest first. */
public final class Palette {

    public static final Map<String, Integer> COLOURS;

    static {
        Map<String, Integer> colours = new LinkedHashMap<>();
        colours.put("white", 0xF2F2F0);
        colours.put("yellow", 0xF5E34A);
        colours.put("gold", 0xE0B43C);
        colours.put("lime", 0x9CCB3B);
        colours.put("iron", 0x9AA0A8);
        colours.put("orange", 0xEE8A1D);
        colours.put("pink", 0xD9749F);
        colours.put("cyan", 0x3CB8C4);
        colours.put("bronze", 0xB0713A);
        colours.put("green", 0x3E9B4F);
        colours.put("copper", 0xC8552D);
        colours.put("purple", 0x7B4BB0);
        colours.put("blue", 0x3465C8);
        colours.put("red", 0xC62F2F);
        colours.put("dark-red", 0x7A2E24);
        colours.put("black", 0x2A2A2E);
        COLOURS = Collections.unmodifiableMap(colours);
    }

    private Palette() {}
}
