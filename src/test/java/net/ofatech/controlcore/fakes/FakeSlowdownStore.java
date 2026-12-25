package net.ofatech.controlcore.fakes;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;

public final class FakeSlowdownStore implements SlowdownStore {

    public volatile SlowdownState state = SlowdownState.NONE;
    public boolean writable = true;
    public boolean usable = true;

    @Override
    public boolean usable() {
        return usable;
    }

    @Override
    public SlowdownState load() {
        return state;
    }

    /** Set to make saves wait, like a slow disk; they give up waiting after 5 seconds. */
    public volatile CountDownLatch block;

    public volatile CountDownLatch writing = new CountDownLatch(1);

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
    public boolean save(SlowdownState next) {
        waitForDisk();
        if (saveThrows != null) {
            throw saveThrows;
        }
        if (writable) {
            state = next;
        }
        return writable;
    }
}
