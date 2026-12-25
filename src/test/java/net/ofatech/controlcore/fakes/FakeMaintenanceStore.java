package net.ofatech.controlcore.fakes;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.model.server.MaintenanceState;
import net.ofatech.controlcore.domain.ports.config.MaintenanceStore;

public final class FakeMaintenanceStore implements MaintenanceStore {

    public volatile MaintenanceState state = MaintenanceState.OFF;
    public boolean failWrites;
    public boolean failReads;
    public boolean readOnly;

    @Override
    public boolean usable() {
        return !readOnly;
    }

    @Override
    public MaintenanceState load() {
        if (failReads) {
            throw new IllegalStateException("MaintenanceState.json is unreadable");
        }
        return state;
    }

    /** Set to make saves wait, like a slow disk; they give up waiting after 5 seconds. */
    public volatile CountDownLatch block;

    public final CountDownLatch writing = new CountDownLatch(1);

    private void waitForDisk() {
        CountDownLatch gate = block;
        if (gate == null) {
            return;
        }
        writing.countDown();
        try {
            gate.await(5, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            throw new IllegalStateException(e);
        }
    }

    public volatile Error saveThrows;

    @Override
    public boolean save(MaintenanceState changed) {
        waitForDisk();
        if (saveThrows != null) {
            throw saveThrows;
        }
        if (failWrites) {
            return false;
        }
        state = changed;
        return true;
    }
}
