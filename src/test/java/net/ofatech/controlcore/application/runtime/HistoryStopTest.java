package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.Test;

class HistoryStopTest {

    @Test
    void waitingHistoryLinesGetOneMoreTryAtACleanStop() {
        FakePlatform platform = new FakePlatform();
        ModRuntime runtime = new ModRuntime(platform, RuntimeTestBase.class.getClassLoader());
        runtime.setup();
        runtime.start();
        int before = platform.changeLog.flushes;

        runtime.shutdown();

        assertThat(platform.changeLog.flushes).isGreaterThan(before);
    }
}
