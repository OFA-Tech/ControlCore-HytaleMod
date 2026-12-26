package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;

public final class FakeModerationStore implements ModerationStore {

    public volatile ModerationData data = ModerationData.EMPTY;
    public boolean writable = true;
    public boolean usable = true;
    public boolean readable = true;

    @Override
    public boolean readable() {
        return readable;
    }

    @Override
    public ModerationData load() {
        return data;
    }

    @Override
    public boolean usable() {
        return usable;
    }

    @Override
    public boolean save(ModerationData next) {
        if (!writable) {
            return false;
        }
        data = next;
        return true;
    }
}
