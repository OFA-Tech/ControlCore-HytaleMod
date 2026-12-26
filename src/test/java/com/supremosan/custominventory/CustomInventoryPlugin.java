package com.supremosan.custominventory;

import com.supremosan.custominventory.api.InventoryButtonDefinition;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Stands in for the API of the inventory mod that ControlCore reaches by name. Only the names ControlCore asks for
 * exist. Lives in the tests so no real jar of that mod is needed.
 */
public final class CustomInventoryPlugin {

    public static final List<InventoryButtonDefinition> REGISTERED = new ArrayList<>();
    public static final List<String> CLOSED = new ArrayList<>();
    public static RuntimeException rejects;

    private static final CustomInventoryPlugin INSTANCE = new CustomInventoryPlugin();

    private final InventoryRegistry registry = new InventoryRegistry();

    private CustomInventoryPlugin() {}

    public static void reset() {
        REGISTERED.clear();
        CLOSED.clear();
        rejects = null;
    }

    public static CustomInventoryPlugin get() {
        return INSTANCE;
    }

    public InventoryRegistry getInventoryRegistry() {
        return registry;
    }

    /** What the game hands to the button: a context with the player reference. */
    public static final class ButtonContext {

        private final PlayerReference playerRef;

        public ButtonContext(UUID player) {
            this.playerRef = new PlayerReference(player);
        }

        public PlayerReference playerRef() {
            return playerRef;
        }
    }

    public static final class PlayerReference {

        private final UUID uuid;

        PlayerReference(UUID uuid) {
            this.uuid = uuid;
        }

        public UUID getUuid() {
            return uuid;
        }
    }
}
