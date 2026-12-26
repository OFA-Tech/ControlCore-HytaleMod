package com.supremosan.custominventory;

import com.supremosan.custominventory.api.InventoryButtonDefinition;

public final class InventoryRegistry {

    public AutoCloseable registerInventoryButton(InventoryButtonDefinition definition) {
        if (CustomInventoryPlugin.rejects != null) {
            throw CustomInventoryPlugin.rejects;
        }
        CustomInventoryPlugin.REGISTERED.add(definition);
        return () -> CustomInventoryPlugin.CLOSED.add(definition.id());
    }
}
