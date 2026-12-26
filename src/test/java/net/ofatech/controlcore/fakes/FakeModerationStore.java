package net.ofatech.controlcore.fakes;

import java.util.HashSet;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.moderation.ModerationData;
import net.ofatech.controlcore.domain.ports.config.ModerationStore;

public final class FakeModerationStore implements ModerationStore {

    public volatile ModerationData data = ModerationData.EMPTY;
    public boolean writable = true;
    public boolean usable = true;
    public boolean readable = true;
    public boolean copiesStuck;
    public final Set<PlayerId> erasedCopiesOf = new HashSet<>();

    @Override
    public boolean deleteCopies(Set<PlayerId> players) {
        if (copiesStuck) {
            return false;
        }
        erasedCopiesOf.addAll(players);
        return true;
    }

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
