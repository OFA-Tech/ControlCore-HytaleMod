package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.domain.ports.game.RecolourPictures;

public final class FakeRecolourPictures implements RecolourPictures {

    public final List<Job> painted = new ArrayList<>();

    @Override
    public void paint(List<Job> jobs) {
        painted.addAll(jobs);
    }
}
