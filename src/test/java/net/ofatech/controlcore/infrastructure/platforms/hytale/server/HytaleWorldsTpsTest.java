package net.ofatech.controlcore.infrastructure.platforms.hytale.server;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import net.ofatech.controlcore.fakes.FakeSettingStore;
import net.ofatech.controlcore.fakes.RecordingLog;
import net.ofatech.controlcore.infrastructure.persistence.DeathRuleRows;
import org.junit.jupiter.api.Test;

/** The saved ticks per second of a world come back when the world unloads and loads again. */
class HytaleWorldsTpsTest {

    private final FakeSettingStore store = new FakeSettingStore();
    private final RecordingLog log = new RecordingLog();
    private final HytaleWorlds worlds = new HytaleWorlds(store, new DeathRuleRows(store, log), log);

    /** A world that runs a task at once, drops it, or refuses it, as a closing one does. */
    private static final class Fake implements HytaleWorlds.Ticking {

        private final String name;
        int tps = 30;
        int sets;
        Consumer<Runnable> how = Runnable::run;

        Fake(String name) {
            this.name = name;
        }

        @Override
        public String name() {
            return name;
        }

        @Override
        public int tps() {
            return tps;
        }

        @Override
        public void setTps(int tps) {
            this.tps = tps;
            sets++;
        }

        @Override
        public java.util.concurrent.Executor tasks() {
            return how::accept;
        }
    }

    private void saved(String world, int tps) {
        store.values.put(HytaleWorlds.extraId(world, "Tps"), Integer.toString(tps));
    }

    @Test
    void aWorldThatUnloadsAndComesBackGetsItsSavedRateAgain() {
        saved("moons", 20);
        Fake first = new Fake("moons");
        worlds.applySaved(List.of(first));
        assertThat(first.tps).isEqualTo(20);

        worlds.applySaved(List.of());
        Fake back = new Fake("moons");
        worlds.applySaved(List.of(back));

        assertThat(back.tps).isEqualTo(20);
        assertThat(back.sets).isEqualTo(1);
    }

    @Test
    void aWorldThatStaysLoadedIsNotSetAgainAtEveryCall() {
        saved("moons", 20);
        Fake moons = new Fake("moons");
        worlds.applySaved(List.of(moons));
        moons.tps = 25;
        worlds.applySaved(List.of(moons));

        assertThat(moons.sets).isEqualTo(1);
        assertThat(moons.tps).isEqualTo(25);
    }

    @Test
    void aWorldThatAlreadyRunsAtTheSavedRateGetsNoTask() {
        saved("moons", 20);
        Fake moons = new Fake("moons");
        moons.tps = 20;
        List<Runnable> taken = new ArrayList<>();
        moons.how = taken::add;

        worlds.applySaved(List.of(moons));

        assertThat(taken).isEmpty();
    }

    @Test
    void aWorldThatDroppedTheTaskIsTriedAgainTheNextTime() {
        saved("moons", 20);
        List<Runnable> taken = new ArrayList<>();
        Fake closing = new Fake("moons");
        closing.how = task -> {
            if (task instanceof java.util.concurrent.FutureTask<?> future) {
                future.cancel(false);
            }
            taken.add(task);
        };
        worlds.applySaved(List.of(closing));
        assertThat(closing.tps).isEqualTo(30);

        Fake open = new Fake("moons");
        worlds.applySaved(List.of(open));

        assertThat(open.tps).isEqualTo(20);
    }

    @Test
    void aWorldThatRefusesTheTaskIsTriedAgainTheNextTime() {
        saved("moons", 20);
        Fake closing = new Fake("moons");
        closing.how = task -> {
            throw new RejectedExecutionException("closing");
        };
        worlds.applySaved(List.of(closing));

        Fake open = new Fake("moons");
        worlds.applySaved(List.of(open));

        assertThat(open.tps).isEqualTo(20);
    }

    @Test
    void oneWorldThatUnloadsDoesNotMakeTheOthersGetSetAgain() {
        saved("moons", 20);
        saved("suns", 15);
        Fake moons = new Fake("moons");
        Fake suns = new Fake("suns");
        worlds.applySaved(List.of(moons, suns));
        worlds.applySaved(List.of(moons));

        assertThat(moons.sets).isEqualTo(1);
        assertThat(suns.sets).isEqualTo(1);
    }

    @Test
    void aSavedRateThatIsNotANumberIsLoggedAndTheWorldKeepsItsOwn() {
        store.values.put(HytaleWorlds.extraId("moons", "Tps"), "fast");
        Fake moons = new Fake("moons");
        worlds.applySaved(List.of(moons));

        assertThat(moons.tps).isEqualTo(30);
        assertThat(log.lines).anyMatch(line -> line.startsWith("WARN") && line.contains("moons"));
    }
}
