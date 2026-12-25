package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.event.events.player.PlayerChatEvent;
import com.hypixel.hytale.server.core.universe.PlayerRef;
import java.util.AbstractList;
import java.util.List;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class HytaleChatGateTest {

    @Test
    void oneListenerWhoseCheckFailsDoesNotDecideForTheOthers() {
        var log = new RecordingLog();

        var kept = HytaleChatGate.keeping(
                List.of("hears", "broken", "ignores"),
                listener -> {
                    if (listener.equals("broken")) {
                        throw new IllegalStateException();
                    }
                    return listener.equals("hears");
                },
                log);

        assertThat(kept).containsExactly("hears", "broken");
        assertThat(log.lines).hasSize(1);
    }

    private static final PlayerId SENDER = PlayerId.of(java.util.UUID.randomUUID());

    private static IllegalStateException quoting(String text) {
        return new IllegalStateException("cannot take " + text);
    }

    @Test
    void aFailingChatCheckDoesNotPutWhatWasTypedInTheLog() {
        var log = new RecordingLog();
        ChatGate.Listener check = (sender, name, text) -> {
            throw quoting(text);
        };

        HytaleChatGate.allowed(List.of(check), SENDER, "Bob", "hunter2", log);

        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("hunter2"));
    }

    @Test
    void aFailingChatObserverDoesNotPutWhatWasTypedInTheLog() {
        var log = new RecordingLog();
        ChatGate.Observer observer = (sender, name, text) -> {
            throw quoting(text);
        };

        HytaleChatGate.tell(List.of(observer), SENDER, "Bob", "hunter2", log);

        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("hunter2"));
    }

    @Test
    void aChatMessageWhoseListenersCannotBeReadIsLeftAloneAndNotQuotedInTheLog() {
        var log = new RecordingLog();
        List<PlayerRef> unreadable = new AbstractList<>() {
            @Override
            public PlayerRef get(int index) {
                throw quoting("hunter2");
            }

            @Override
            public int size() {
                return 1;
            }
        };
        var event = new PlayerChatEvent(null, unreadable, "hunter2");

        new HytaleChatGate(null, log).hideFromThoseWhoIgnore(event, SENDER);

        assertThat(event.getTargets()).isSameAs(unreadable);
        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("hunter2"));
    }

    @Test
    void aFailingIgnoreCheckDoesNotPutItsMessageInTheLog() {
        var log = new RecordingLog();

        HytaleChatGate.keeping(
                List.of("listener"),
                listener -> {
                    throw quoting("hunter2");
                },
                log);

        assertThat(log.lines).hasSize(1).noneMatch(line -> line.contains("hunter2"));
    }
}
