package net.ofatech.controlcore.application.hub;

import java.util.Optional;

public final class ConfirmGate {

    private final long millis;
    private Optional<String> armed = Optional.empty();
    private long armedAt;

    public ConfirmGate(long millis) {
        this.millis = millis;
    }

    public boolean confirmed(String key) {
        long now = System.currentTimeMillis();
        if (armed.filter(key::equals).isPresent() && now - armedAt < millis) {
            armed = Optional.empty();
            return true;
        }
        armed = Optional.of(key);
        armedAt = now;
        return false;
    }

    public void disarm() {
        armed = Optional.empty();
    }
}
