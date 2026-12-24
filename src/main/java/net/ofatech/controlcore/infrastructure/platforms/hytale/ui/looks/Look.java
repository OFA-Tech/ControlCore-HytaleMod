package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

/** A set of colours and sprites for ControlCore's pages; every look has its own copy of each layout. */
public record Look(String folder) {

    public static final Look SLATE = new Look("Slate");

    /** The look with this id: {@code blood-moon} lives in the folder {@code BloodMoon}. */
    public static Look of(String id) {
        return new Look(Arrays.stream(id.split("-"))
                .map(word -> word.substring(0, 1).toUpperCase(Locale.ROOT) + word.substring(1))
                .collect(Collectors.joining()));
    }

    public String layout(String name) {
        return "Pages/ControlCore/Looks/" + folder + "/" + name;
    }

    public String kit() {
        return layout("Kit.ui");
    }
}
