package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.MessagesApi;
import net.ofatech.controlcore.application.players.ChatFilter;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.settings.SettingScope;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Runtime behaviour of the chat filter and anti-spam through the real chat gate and MessagesApi. */
class ChatFilterRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo alice;
    private PlayerInfo bob;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        alice = normal("Alice");
        bob = nonExempt("Bob");
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(),
                List.of(
                        "admin",
                        "settings",
                        "announcements",
                        "backups",
                        "bans",
                        "players",
                        "restart",
                        "maintenance",
                        "history",
                        "history.rollback",
                        "snapshots"));
        return player;
    }

    private PlayerInfo nonExempt(String name) {
        PlayerInfo player = normal(name);
        var denied = new java.util.ArrayList<>(platform.deniedNodesFor.get(player.id()));
        denied.add("players.chat.exempt");
        platform.deniedNodesFor.put(player.id(), denied);
        return player;
    }

    private void set(String id, String value) {
        assertThat(run("cc-set", admin, Map.of("id", id, "value", value))).doesNotStartWith("refused");
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        var result = platform.commands.run(command, player, args);
        return result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private static MessagesApi api() {
        return ControlCoreApi.get().messages();
    }

    @Test
    void blockedLineThroughGateReachesNeitherRecentChatNorReport() {
        set("controlcore:chat-filter-words", "secret");
        assertThat(platform.chat.say(bob.id(), "Bob", "this is secret")).isFalse();

        assertThat(ControlCoreApi.get().players().recentChat()).isEmpty();
        assertThat(platform.reports.files).isEmpty();
    }

    @Test
    void blockedPrivateMessageReachesNeitherTarget() {
        set("controlcore:chat-filter-words", "secret");
        Result<Void> sent = api().send(bob.id(), alice.id(), "secret");
        assertThat(sent.isFailure()).isTrue();
        assertThat(sent.error().code()).isEqualTo("Chat.Blocked");
        assertThat(platform.messenger.textsTo(alice.id())).isEmpty();
    }

    @Test
    void mutedSenderIsRefusedThroughGate() {
        run("cc-mute", admin, Map.of("player", "Bob", "length", "1m"));
        assertThat(platform.chat.say(bob.id(), "Bob", "hi")).isFalse();
    }

    @Test
    void exemptSenderAllowedBlockedWordThroughGate() {
        set("controlcore:chat-filter-words", "secret");
        assertThat(platform.chat.say(alice.id(), "Alice", "this is secret")).isTrue();
    }

    @Test
    void concurrentThreadsThroughGate() {
        set("controlcore:chat-filter-words", "secret");
        ExecutorService pool = Executors.newFixedThreadPool(8);
        CountDownLatch latch = new CountDownLatch(200);
        for (int i = 0; i < 200; i++) {
            int message = i;
            pool.submit(() -> {
                platform.chat.say(bob.id(), "Bob", "line " + message);
                latch.countDown();
            });
        }
        boolean done;
        try {
            done = latch.await(10, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            done = false;
        }
        assertThat(done).isTrue();
        pool.shutdown();
    }

    @Test
    void realLeaveThroughPlayersServiceClearsMemory() {
        var filter = service(ChatFilter.class);
        set("controlcore:chat-spam-max-lines", "2");
        platform.chat.say(bob.id(), "Bob", "a");
        platform.chat.say(bob.id(), "Bob", "b");
        assertThat(platform.chat.say(bob.id(), "Bob", "c")).isFalse();

        platform.connectedPublisher.publish(new PlayerLeft(bob));
        platform.players.leave(bob);

        PlayerId bobId = bob.id();
        PlayerInfo bobAgain = nonExempt("Bob");
        assertThat(bobAgain.id()).isEqualTo(bobId);
        // Memory was cleared on leave: Bob can send again without an immediate refusal.
        assertThat(platform.chat.say(bobAgain.id(), "Bob", "a")).isTrue();
    }

    @Test
    void healthCountIncrementsOnBlock() {
        var filter = service(ChatFilter.class);
        set("controlcore:chat-filter-words", "secret");
        assertThat(filter.blockedCount()).isZero();
        platform.chat.say(bob.id(), "Bob", "secret");
        assertThat(filter.blockedCount()).isEqualTo(1);
    }

    @Test
    void slowDownSentenceShowsSecondsInThreeLanguages() {
        var texts = service(Texts.class);
        for (String language : Texts.LANGUAGES) {
            String slow = texts.forLanguage(language).t("controlcore.chat.slow", "seconds", "5");
            assertThat(slow).as("language " + language).contains("5");
            assertThat(slow).as("language " + language).doesNotContain("{seconds}");
        }
    }

    @Test
    void wholeWordsOnlyBlockAtWordBoundariesThroughTheGate() {
        set("controlcore:chat-filter-words", "ass");
        assertThat(platform.chat.say(bob.id(), "Bob", "assassin")).isTrue();
        assertThat(platform.chat.say(bob.id(), "Bob", "ass")).isFalse();
    }

    @Test
    void anywhereBlocksInsideWordsThroughTheGate() {
        set("controlcore:chat-filter-anywhere", "ass");
        assertThat(platform.chat.say(bob.id(), "Bob", "assassin")).isFalse();
        assertThat(platform.chat.say(bob.id(), "Bob", "grass")).isFalse();
    }

    @Test
    void aWordInBothListsCountsOnceOnHealth() {
        var filter = service(ChatFilter.class);
        set("controlcore:chat-filter-words", "secret");
        set("controlcore:chat-filter-anywhere", "secret");
        assertThat(filter.blockedCount()).isZero();
        platform.chat.say(bob.id(), "Bob", "secret");
        assertThat(filter.blockedCount()).isEqualTo(1);
    }

    @Test
    void changingEitherListWorksAtOnce() {
        set("controlcore:chat-filter-words", "hunter2");
        assertThat(platform.chat.say(bob.id(), "Bob", "hunter2")).isFalse();
        set("controlcore:chat-filter-anywhere", "swordfish");
        assertThat(platform.chat.say(bob.id(), "Bob", "swordfish")).isFalse();
        // Refusals clear after the minute-long refusal window: no mute yet.
        platform.clock.now = platform.clock.now().plus(Duration.ofMinutes(1)).plusSeconds(1);
        set("controlcore:chat-filter-words", "");
        assertThat(platform.chat.say(bob.id(), "Bob", "hunter2")).isTrue();
        assertThat(platform.chat.say(bob.id(), "Bob", "swordfish")).isFalse();
        set("controlcore:chat-filter-anywhere", "");
        assertThat(platform.chat.say(bob.id(), "Bob", "swordfish")).isTrue();
    }

    @Test
    void emptyAndBlankRefusalMessageGiveTheTranslatedSentence() {
        set("controlcore:chat-filter-message", "");
        set("controlcore:chat-filter-words", "secret");
        assertThat(platform.chat.say(bob.id(), "Bob", "secret")).isFalse();
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Message not sent: it holds a blocked word");

        set("controlcore:chat-filter-message", "   ");
        platform.chat.say(bob.id(), "Bob", "secret");
        assertThat(platform.messenger.textsTo(bob.id()))
                .containsExactly(
                        "Message not sent: it holds a blocked word", "Message not sent: it holds a blocked word");
    }

    @Test
    void markupAndSecondsInRefusalMessageAreLiteralInPublicChat() {
        set("controlcore:chat-filter-message", "<b>No chat: wait {seconds}</b>");
        set("controlcore:chat-filter-words", "secret");
        assertThat(platform.chat.say(bob.id(), "Bob", "secret")).isFalse();
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("<b>No chat: wait {seconds}</b>");
    }

    @Test
    void markupAndSecondsInRefusalMessageAreLiteralInPrivateMessages() {
        set("controlcore:chat-filter-message", "<b>No chat: wait {seconds}</b>");
        set("controlcore:chat-filter-words", "secret");
        Result<Void> sent = api().send(bob.id(), alice.id(), "secret");
        assertThat(sent.isFailure()).isTrue();
        assertThat(sent.error().code()).isEqualTo("Chat.Blocked");
        assertThat(sent.error().description()).isEqualTo("<b>No chat: wait {seconds}</b>");
    }

    @Test
    void refusalMessageTooLongIsRefused() {
        String tooLong = "x".repeat(257);
        assertThat(run("cc-set", admin, Map.of("id", "controlcore:chat-filter-message", "value", tooLong)))
                .startsWith("refused");
    }

    @Test
    void sevenChatSettingsAreOnAdminScreen() {
        var registry = service(net.ofatech.controlcore.application.settings.SettingsRegistry.class);
        List<String> ids = registry.snapshot(SettingScope.SERVER, Optional.empty()).stream()
                .map(snapshot -> snapshot.id().toString())
                .filter(id -> id.startsWith("controlcore:chat-"))
                .toList();
        assertThat(ids)
                .containsExactlyInAnyOrder(
                        "controlcore:chat-filter-anywhere",
                        "controlcore:chat-filter-message",
                        "controlcore:chat-filter-words",
                        "controlcore:chat-spam-max-lines",
                        "controlcore:chat-spam-window-seconds",
                        "controlcore:chat-spam-max-same",
                        "controlcore:chat-spam-same-seconds");
    }
}
