package net.ofatech.controlcore.fakes;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.domain.ports.config.SaveText;

/** Counts how many times saved text was opened and parsed. */
public final class CountingSaveText implements SaveText {

    public final AtomicInteger reads = new AtomicInteger();
    private final SaveText inner;

    public CountingSaveText(SaveText inner) {
        this.inner = inner;
    }

    @Override
    public String wrap(int version, String json) {
        return inner.wrap(version, json);
    }

    @Override
    public Optional<Found> read(String text) {
        reads.incrementAndGet();
        return inner.read(text);
    }

    @Override
    public boolean isJson(String text) {
        return inner.isJson(text);
    }
}
