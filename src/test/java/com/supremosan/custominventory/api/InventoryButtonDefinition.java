package com.supremosan.custominventory.api;

import java.util.function.Consumer;

public final class InventoryButtonDefinition {

    private final String id;
    private final String title;
    private final int order;
    private final Consumer<Object> action;

    public InventoryButtonDefinition(String id, String title, int order, Consumer<Object> action) {
        this.id = id;
        this.title = title;
        this.order = order;
        this.action = action;
    }

    public String id() {
        return id;
    }

    public String title() {
        return title;
    }

    public int order() {
        return order;
    }

    public Consumer<Object> action() {
        return action;
    }
}
