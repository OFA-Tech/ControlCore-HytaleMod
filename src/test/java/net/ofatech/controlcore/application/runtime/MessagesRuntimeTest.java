package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.MessagesApi;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Private messages reach one player, and a player who is ignored cannot tell. */
class MessagesRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo alice;
    private PlayerInfo bob;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        alice = normal("Alice");
        bob = normal("Bob");
    }

    @Test
    void aMessageReachesOnlyItsPlayerAndCanBeAnswered() {
        String sent = msg(alice, "Bob", "don't move, I'm coming");

        assertThat(sent).startsWith("To Bob: don't move, I'm coming");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: don't move, I'm coming");
        assertThat(platform.messenger.textsTo(admin.id())).isEmpty();
        assertThat(run("cc-reply", bob, Map.of("text", "ok"))).startsWith("To Alice: ok");
        assertThat(platform.messenger.textsTo(alice.id())).containsExactly("From Bob: ok");
    }

    @Test
    void theServerLogIsMentionedOnceASession() {
        assertThat(msg(alice, "Bob", "one")).contains("server's log keeps commands");
        assertThat(msg(alice, "Bob", "two")).doesNotContain("log");

        platform.connectedPublisher.publish(new PlayerLeft(alice));
        platform.players.leave(alice);
        platform.players.join("Alice");

        assertThat(msg(alice, "Bob", "three")).contains("server's log keeps commands");
    }

    @Test
    void nothingOfAMessageIsLoggedByUs() {
        msg(alice, "Bob", "secretword");
        api().send(alice.id(), bob.id(), "otherword");

        assertThat(platform.log.contains("secretword")).isFalse();
        assertThat(platform.log.contains("otherword")).isFalse();
    }

    @Test
    void anIgnoredSenderGetsTheSameAnswerAndNothingArrives() {
        String before = msg(alice, "Bob", "hello");
        run("cc-ignore", bob, Map.of("player", "Alice"));
        platform.messenger.sent.clear();

        String after = msg(alice, "Bob", "hello");

        assertThat(before).startsWith(after);
        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
        assertThat(run("cc-ignored", bob, Map.of())).contains("Alice");
        run("cc-unignore", bob, Map.of("player", "Alice"));
        msg(alice, "Bob", "back");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: back");
    }

    @Test
    void publicChatOfAnIgnoredPlayerIsHidden() {
        run("cc-ignore", bob, Map.of("player", "Alice"));

        assertThat(platform.chat.hears(bob.id(), alice.id())).isFalse();
        assertThat(platform.chat.hears(admin.id(), alice.id())).isTrue();
        set("controlcore:ignore-hides-chat", "false");
        assertThat(platform.chat.hears(bob.id(), alice.id())).isTrue();
    }

    @Test
    void anAdminAlwaysArrives() {
        assertThat(run("cc-ignore", bob, Map.of("player", "Admin"))).doesNotStartWith("refused");

        msg(admin, "Bob", "read the rules");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Admin: read the rules");
        assertThat(platform.chat.hears(bob.id(), admin.id())).isTrue();
    }

    @Test
    void aPlayerWhoIgnoresSomebodyCannotWriteToThem() {
        run("cc-ignore", bob, Map.of("player", "Alice"));

        assertThat(msg(bob, "Alice", "hi")).isEqualTo("refused: Messages.YouIgnoreThem");
    }

    @Test
    void mutedPlayersTooManyMessagesAndBadTextAreRefusedForModsToo() {
        for (int i = 0; i < 5; i++) {
            assertThat(api().send(alice.id(), bob.id(), "n" + i).isSuccess()).isTrue();
        }
        assertThat(code(api().send(alice.id(), bob.id(), "six"))).isEqualTo("Messages.TooFast");
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(11));
        assertThat(code(api().send(alice.id(), bob.id(), "x".repeat(257)))).isEqualTo("Messages.BadText");
        assertThat(code(api().send(alice.id(), bob.id(), "two\nlines"))).isEqualTo("Messages.BadText");
        assertThat(code(api().send(alice.id(), alice.id(), "me"))).isEqualTo("Messages.Self");
        run("cc-mute", admin, Map.of("player", "Alice", "length", "1h"));
        assertThat(code(api().send(alice.id(), bob.id(), "hi"))).isEqualTo("Messages.Muted");
        set("controlcore:private-messages", "false");
        assertThat(code(api().send(bob.id(), alice.id(), "hi"))).isEqualTo("Messages.Off");
    }

    @Test
    void actingForAPlayerIsOnlyThatPlayer() {
        MessagesApi asAlice = api().actingFor(alice.id());

        assertThat(code(asAlice.send(bob.id(), alice.id(), "forged"))).isEqualTo("Messages.NotYours");
        assertThat(code(asAlice.ignore(bob.id(), alice.id()))).isEqualTo("Messages.NotYours");
        assertThat(asAlice.ignore(alice.id(), bob.id()).isSuccess()).isTrue();
        assertThat(asAlice.ignored(alice.id())).containsExactly(bob.id());
        assertThat(api().actingFor(bob.id()).ignored(alice.id())).isEmpty();
    }

    @Test
    void theIgnoreListSurvivesAndIsLimited() {
        run("cc-ignore", bob, Map.of("player", "Alice"));
        for (int i = 0; i < 99; i++) {
            PlayerInfo other = normal("P" + i);
            assertThat(api().ignore(bob.id(), other.id()).isSuccess()).isTrue();
        }

        assertThat(code(api().ignore(bob.id(), admin.id()))).isEqualTo("Messages.IgnoreFull");
    }

    @Test
    void anIgnoredSenderCannotTellFromAnswersOrErrorCodes() {
        msg(alice, "Bob", "first");
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(11));
        List<String> ignoredNot = answers();
        platform.clock.now = platform.clock.now.plus(Duration.ofSeconds(11));
        run("cc-ignore", bob, Map.of("player", "Alice"));

        assertThat(answers()).isEqualTo(ignoredNot);
    }

    private List<String> answers() {
        var answers = new java.util.ArrayList<String>();
        for (int i = 0; i < 4; i++) {
            answers.add(msg(alice, "Bob", "same"));
        }
        answers.add(run("cc-reply", alice, Map.of("text", "same")));
        answers.add(code(api().send(alice.id(), bob.id(), "same")));
        answers.add(code(api().send(alice.id(), bob.id(), "same")));
        return answers;
    }

    @Test
    void aDamagedIgnoreEntryIsSkipped() {
        run("cc-ignore", bob, Map.of("player", "Alice"));
        String stored = platform.playerData.get(bob.id(), "messages.ignored").orElseThrow();
        platform.playerData.put(bob.id(), "messages.ignored", "broken,," + stored);

        assertThat(api().ignored(bob.id())).containsExactly(alice.id());
        assertThat(code(api().send(bob.id(), admin.id(), "hi"))).isEqualTo("ok");
        assertThat(platform.chat.hears(bob.id(), alice.id())).isFalse();
    }

    @Test
    void aRefusedCommandAlsoSaysThatTheServerLogKeepsIt() {
        run("cc-mute", admin, Map.of("player", "Alice", "length", "1h"));
        platform.messenger.sent.clear();

        assertThat(msg(alice, "Bob", "hi")).isEqualTo("refused: Messages.Muted");
        msg(alice, "Nobody", "hi");

        assertThat(platform.messenger.textsTo(alice.id()))
                .singleElement()
                .asString()
                .contains("server's log keeps commands");
    }

    @Test
    void leavingAndComingBackDoesNotResetTheLimit() {
        for (int i = 0; i < 5; i++) {
            api().send(alice.id(), bob.id(), "n" + i);
        }
        platform.connectedPublisher.publish(new PlayerLeft(alice));
        platform.players.leave(alice);
        alice = normal("Alice");

        assertThat(code(api().send(alice.id(), bob.id(), "again"))).isEqualTo("Messages.TooFast");
    }

    @Test
    void onlyBlankLookingLettersIsAnEmptyMessage() {
        assertThat(code(api().send(alice.id(), bob.id(), "\u3164\u115F \u2800")))
                .isEqualTo("Messages.BadText");
        assertThat(code(api().send(alice.id(), bob.id(), "a\u2800"))).isEqualTo("ok");
    }

    @Test
    void joinedEmojiArriveAndTheOtherHiddenCharactersDoNot() {
        String family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67";

        assertThat(code(api().send(alice.id(), bob.id(), family))).isEqualTo("ok");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: " + family);
        assertThat(code(api().send(alice.id(), bob.id(), "a\u202Eb"))).isEqualTo("Messages.BadText");
        assertThat(code(api().send(alice.id(), bob.id(), "a\u200Bb"))).isEqualTo("Messages.BadText");
        assertThat(code(api().send(alice.id(), bob.id(), "\u200D\u200D"))).isEqualTo("Messages.BadText");
    }

    @Test
    void placeholderNamesInATextArriveUnchanged() {
        String echo = msg(alice, "Bob", "a {player} {text} b");

        assertThat(echo).startsWith("To Bob: a {player} {text} b\n");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("From Alice: a {player} {text} b");
    }

    @Test
    void anUnknownHealthButtonIsAFailureAndNotAnError() {
        platform.commands.run("cc-hub", admin, Map.of());

        assertThat(platform.controlPanel
                        .lastContent
                        .diagnostics()
                        .orElseThrow()
                        .act("nope")
                        .isFailure())
                .isTrue();
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(),
                java.util.List.of(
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

    private static MessagesApi api() {
        return ControlCoreApi.get().messages();
    }

    private static String code(Result<?> result) {
        return result.isSuccess() ? "ok" : result.error().code();
    }

    private String msg(PlayerInfo from, String to, String text) {
        return run("cc-msg", from, Map.of("player", to, "text", text));
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        var result = platform.commands.run(command, player, args);
        return result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
    }

    private void set(String id, String value) {
        assertThat(run("cc-set", admin, Map.of("id", id, "value", value))).doesNotStartWith("refused");
    }
}
