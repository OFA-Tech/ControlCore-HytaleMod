package net.ofatech.controlcore.domain.ports.config;

import java.util.Map;
import java.util.Optional;

/** The stored layers of one setting: its values by world name, and its server default. */
public record LayerValues(Map<String, String> world, Optional<String> server) {

    public static final LayerValues EMPTY = new LayerValues(Map.of(), Optional.empty());

    public LayerValues {
        world = Map.copyOf(world);
    }
}
