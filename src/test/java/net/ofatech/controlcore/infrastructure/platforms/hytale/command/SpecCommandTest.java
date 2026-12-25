package net.ofatech.controlcore.infrastructure.platforms.hytale.command;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.CommandSender;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.ports.command.CommandSpec;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class SpecCommandTest {

    private final RecordingLog log = new RecordingLog();

    @Test
    void aCommandThatFailsInAnyWayIsAnsweredAndItsMessageIsNotLogged() {
        for (Throwable thrown : new Throwable[] {
            new IllegalStateException("value s3cr3t"),
            new NoSuchMethodError("value s3cr3t"),
            new AssertionError("value s3cr3t")
        }) {
            assertThat(SpecCommand.guarded("x", log, () -> sneaky(thrown))).isEmpty();
        }

        assertThat(log.lines).hasSize(3).noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void runningOutOfMemoryIsPassedOn() {
        assertThatThrownBy(() -> SpecCommand.guarded("x", log, () -> sneaky(new OutOfMemoryError("heap"))))
                .isInstanceOf(OutOfMemoryError.class);
    }

    @Test
    void aLaterAnswerIsSentWhenItComesAndAFailedOneIsSaidWithoutItsMessage() {
        var sent = new java.util.ArrayList<String>();
        var answer = new java.util.concurrent.CompletableFuture<String>();
        var done = SpecCommand.later(Reply.later(answer), "x", log, sent::add, () -> sent.add("failed"));

        assertThat(sent).isEmpty();
        assertThat(done).isNotDone();
        answer.complete("ready");
        SpecCommand.later(
                        Reply.later(java.util.concurrent.CompletableFuture.failedFuture(
                                new IllegalStateException("value s3cr3t"))),
                        "x",
                        log,
                        sent::add,
                        () -> sent.add("failed"))
                .join();

        assertThat(done).isDone();
        assertThat(sent).containsExactly("ready", "failed");
        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("s3cr3t"));
    }

    @Test
    void adminAloneIsEnoughWhereSettingsIsAskedAndNowhereElse() {
        SpecCommand admins = command(CommandSpec.named("a").permission("settings"));
        SpecCommand debug = command(CommandSpec.named("d").permission("debug"));
        SpecCommand open = command(CommandSpec.named("o"));

        assertThat(admins.hasPermission(holding("x.settings"))).isTrue();
        assertThat(admins.hasPermission(holding("x.admin"))).isTrue();
        assertThat(admins.hasPermission(holding())).isFalse();
        assertThat(admins.hasPermission(holding("x.debug", "x.players", "x.history.rollback")))
                .isFalse();
        assertThat(debug.hasPermission(holding("x.admin"))).isFalse();
        assertThat(debug.hasPermission(holding("x.settings"))).isFalse();
        assertThat(debug.hasPermission(holding("x.debug"))).isTrue();
        assertThat(open.hasPermission(holding())).isTrue();
    }

    private SpecCommand command(CommandSpec spec) {
        return new SpecCommand(spec, context -> null, "x", log);
    }

    private static CommandSender holding(String... nodes) {
        Set<String> held = Set.of(nodes);
        return new CommandSender() {
            @Override
            public String getUsername() {
                return "u";
            }

            @Override
            public UUID getUuid() {
                return new UUID(0, 1);
            }

            @Override
            public boolean hasPermission(String id) {
                return held.contains(id);
            }

            @Override
            public boolean hasPermission(String id, boolean def) {
                return held.contains(id);
            }

            @Override
            public void sendMessage(Message message) {}
        };
    }

    private static <T> T sneaky(Throwable thrown) {
        if (thrown instanceof Error error) {
            throw error;
        }
        throw (RuntimeException) thrown;
    }
}
