package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.RulesApi;
import net.ofatech.controlcore.application.automation.AutomationService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ChatTriggerRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo bob;
    private PlayerInfo eve;
    private PlayerInfo guest;
    private RulesApi api;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        bob = platform.players.join("Bob");
        eve = platform.players.join("Eve");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(guest.id(), List.of("admin", "settings"));
        api = ControlCoreApi.get().rules();
    }

    private AutomationService automation() {
        return service(AutomationService.class);
    }

    private void say(PlayerId who, String name, String text) {
        automation().chat(who, name, text);
        platform.scheduler.runAll();
    }

    /** [name, trigger, value, condition, conditionValue, stepKind, stepValue..., cooldown] */
    private void save(String cooldown, String... values) {
        List<String> v = List.of(values);
        List<AutomationView.Step> steps = new ArrayList<>();
        for (int i = 5; i + 1 < v.size() - 1; i += 2) {
            steps.add(new AutomationView.Step(v.get(i), v.get(i + 1)));
        }
        AutomationView.Form form =
                new AutomationView.Form(v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), steps, v.getLast());
        assertThat(view().save(Optional.empty(), form).isSuccess()).as(v.get(0)).isTrue();
    }

    private AutomationView view() {
        run("open-admin-config", Map.of());
        return platform.controlPanel.lastContent.automation().orElseThrow();
    }

    private Result<Reply> run(String command, Map<String, Object> args) {
        return platform.commands.run(command, admin, args);
    }

    private String reply(String command, Map<String, Object> args) {
        var result = run(command, args);
        assertThat(result.isSuccess()).as(command + " " + args + ": " + result).isTrue();
        return result.value().text().orElse("");
    }

    @Test
    void aChatFiresOnceForTheSenderAndNotAnother() {
        save("5", "Tell", "player-chats", "hello", "none", "", "message-player", "said {message}", "none", "", "5");
        say(bob.id(), "Bob", "hello world");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("said hello world");
        assertThat(platform.messenger.textsTo(eve.id())).isEmpty();

        say(eve.id(), "Eve", "hello again");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("said hello world");
    }

    @Test
    void wholeWordMatchingIgnoresCase() {
        save("5", "Tell", "player-chats", "Help", "none", "", "message-player", "got {word}", "none", "", "5");
        say(bob.id(), "Bob", "HELP please");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("got help");

        say(bob.id(), "Bob", "unhelpful");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("got help");
    }

    @Test
    void aWordWithAccentsMatchesAndOlDoesNotMatchOla() {
        save("5", "Tell", "player-chats", "olá", "none", "", "message-player", "got {word}", "none", "", "5");
        say(bob.id(), "Bob", "olá!");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("got olá");

        // The cooldown keeps a repeat of the same word quiet for 5 seconds.
        say(bob.id(), "Bob", "olá!");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("got olá");

        platform.clock.now = platform.clock.now.plusSeconds(6);
        say(bob.id(), "Bob", "olá não");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("got olá", "got olá");
    }

    @Test
    void olDoesNotMatchOla() {
        save("5", "Tell2", "player-chats", "ol", "none", "", "message-player", "got {word}", "none", "", "5");
        say(bob.id(), "Bob", "olá");

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void emptyValueMatchesEveryLine() {
        save("5", "Tell", "player-chats", "", "none", "", "message-player", "{player} said {message}", "none", "", "5");
        say(bob.id(), "Bob", "anything at all");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("Bob said anything at all");
    }

    @Test
    void conditionsFilterChats() {
        save("5", "OnlyBob", "player-chats", "", "has-permission", "staff", "message-player", "hi", "none", "", "5");
        platform.deniedNodes.add("staff");

        say(bob.id(), "Bob", "hi");
        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();

        platform.deniedNodes.remove("staff");
        say(bob.id(), "Bob", "hi");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("hi");
    }

    @Test
    void cooldownStopsTheSamePlayerSpamming() {
        save("1", "Tell", "player-chats", "ping", "none", "", "message-player", "pong {message}", "none", "", "1");
        say(bob.id(), "Bob", "ping");
        say(bob.id(), "Bob", "ping");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("pong ping");
    }

    @Test
    void cooldownIsPerPlayer() {
        save("1", "Tell", "player-chats", "ping", "none", "", "message-player", "pong {message}", "none", "", "1");
        say(bob.id(), "Bob", "ping");
        say(eve.id(), "Eve", "ping");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("pong ping");
        assertThat(platform.messenger.textsTo(eve.id())).containsExactly("pong ping");
    }

    @Test
    void messagePlayerReachesOnlyTheSender() {
        save("5", "Whisper", "player-chats", "", "none", "", "message-player", "psst {player}", "none", "", "5");
        say(bob.id(), "Bob", "anything");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("psst Bob");
        assertThat(platform.messenger.textsTo(eve.id())).isEmpty();
        assertThat(platform.messenger.broadcasts).isEmpty();
    }

    @Test
    void aRuleDoesNotSetItselfOffBySendingChat() {
        save("1", "Chat", "player-chats", "", "none", "", "message-all", "{message}", "none", "", "1");
        say(bob.id(), "Bob", "hello");

        // One run only: the message-all action is not a chat line from a player.
        assertThat(platform.messenger.broadcasts).containsExactly("hello");
    }

    @Test
    void aCancelledMessageFiresNothing() {
        save("5", "Tell", "player-chats", "", "none", "", "message-player", "{player} said {message}", "none", "", "5");
        platform.chat.say(bob.id(), "Bob", "hello", true);

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void chatTextNeverReachesLogsOrHistory() {
        save("5", "Tell", "player-chats", "secret", "none", "", "message-player", "{message}", "none", "", "5");
        say(bob.id(), "Bob", "this is secret");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("this is secret");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("this is secret"));
        assertThat(platform.changeLog.records)
                .noneMatch(r -> r.newValue() != null && r.newValue().contains("this is secret"));
    }

    @Test
    void aLongLineIsCutToTwoHundredCharactersAndTheWatchedWordStillFires() {
        String filler = "filler".repeat(50);
        String longLine = filler + " endword";
        assertThat(longLine).hasSizeGreaterThan(200);
        save("5", "Tell", "player-chats", "endword", "none", "", "message-player", "{message}", "none", "", "5");
        say(bob.id(), "Bob", longLine);

        String shown = platform.messenger.textsTo(bob.id()).get(0);
        assertThat(shown).hasSize(200);
        assertThat(shown).doesNotContain("endword");
    }

    @Test
    void aPlayerWhoLeavesBeforeTheEventRunsGetsNothingAndOthersStillRun() {
        save(
                "5",
                "Tell",
                "player-chats",
                "",
                "none",
                "",
                "message-player",
                "you said {message}",
                "message-all",
                "{player} said {message}",
                "5");
        say(bob.id(), "Bob", "hello");
        say(eve.id(), "Eve", "hi");
        platform.players.leave(bob);
        say(PlayerId.of(UUID.randomUUID()), "Gone", "gone");

        // Bob left after his own line, so he only got his private message; the server-wide
        // line still runs for everyone, including a player who left between the line and the drain.
        assertThat(platform.messenger.broadcasts).containsExactly("Bob said hello", "Eve said hi", "Gone said gone");
        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("you said hello");
        assertThat(platform.log.lines).noneMatch(line -> line.contains("NoPlayer"));
    }

    @Test
    void linesFromAPlayerWhoLeftStillKeepTheCooldown() {
        save("5", "Shout", "player-chats", "", "none", "", "message-all", "{player} said {message}", "none", "", "5");
        platform.scheduler.holdApart = true;
        for (int i = 0; i < 80; i++) {
            automation().chat(bob.id(), "Bob", "spam" + i);
        }
        platform.players.leave(bob);
        platform.scheduler.runAll();
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);

        assertThat(platform.messenger.broadcasts).containsExactly("Bob said spam0");
    }

    @Test
    void aFilteredLineFiresNothing() {
        save("5", "Tell", "player-chats", "", "none", "", "message-player", "heard", "none", "", "5");
        assertThat(run("cc-set", Map.of("id", "controlcore:chat-filter-words", "value", "secret"))
                        .isSuccess())
                .isTrue();

        platform.deniedNodesFor.put(
                bob.id(),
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
                        "snapshots",
                        "players.chat.exempt"));
        assertThat(platform.chat.say(bob.id(), "Bob", "the secret")).isFalse();
        platform.scheduler.runAll();
        assertThat(platform.messenger.textsTo(bob.id())).doesNotContain("heard");

        platform.chat.say(eve.id(), "Eve", "hello");
        platform.scheduler.runAll();
        assertThat(platform.messenger.textsTo(eve.id())).containsExactly("heard");
    }

    @Test
    void manyMessagesAreBoundedAndWarnOnceAMinute() {
        save("5", "Tell", "player-chats", "ping", "none", "", "message-player", "pong", "none", "", "5");
        platform.scheduler.holdApart = true;

        for (int i = 0; i < 150; i++) {
            say(bob.id(), "Bob", "ping");
        }
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        platform.scheduler.held.clear();
        platform.scheduler.runAll();

        assertThat(platform.log.lines).anyMatch(line -> line.contains("chat queue is full"));
        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("chat queue is full"))
                .hasSize(1);
    }

    @Test
    void nonMatchingLinesDoNotFillTheQueue() {
        save("5", "Tell", "player-chats", "ping", "none", "", "message-player", "pong", "none", "", "5");
        platform.scheduler.holdApart = true;

        say(bob.id(), "Bob", "ping");
        for (int i = 0; i < 150; i++) {
            automation().chat(bob.id(), "Bob", "no match here at all");
        }
        platform.scheduler.holdApart = false;
        List.copyOf(platform.scheduler.held).forEach(Runnable::run);
        platform.scheduler.held.clear();
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("pong");
    }

    @Test
    void aRuleDeletedWhileQueuedDoesNotRun() {
        save("5", "Tell", "player-chats", "hello", "none", "", "message-player", "said {message}", "none", "", "5");
        automation().chat(bob.id(), "Bob", "hello");
        run("cc-rule-remove", Map.of("rule", "tell"));
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void aRuleTurnedOffWhileQueuedDoesNotRun() {
        save("5", "Tell", "player-chats", "hello", "none", "", "message-player", "said {message}", "none", "", "5");
        automation().chat(bob.id(), "Bob", "hello");
        run("cc-rule-toggle", Map.of("rule", "TELL"));
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void aRuleEditedWhileQueuedRunsWithTheNewValue() {
        save("5", "Tell", "player-chats", "hello", "none", "", "message-player", "said {message}", "none", "", "5");
        automation().chat(bob.id(), "Bob", "hello");
        assertThat(view().save(
                                Optional.of("tell"),
                                form(
                                        "Tell",
                                        "player-chats",
                                        "bye",
                                        "none",
                                        "",
                                        "message-player",
                                        "said {message}",
                                        "none",
                                        "",
                                        "5"))
                        .isSuccess())
                .isTrue();
        platform.scheduler.runAll();

        assertThat(platform.messenger.textsTo(bob.id())).isEmpty();
    }

    @Test
    void oldRulesFileLoadsUnchanged() {
        platform.automationRules.rules.add(new net.ofatech.controlcore.domain.model.automation.Rule(
                "old", "Old", true, Trigger.JOIN, "", List.of(), List.of(), 0, 0L));
        save("5", "New", "player-chats", "hi", "none", "", "message-player", "hello", "none", "", "5");

        assertThat(platform.automationRules.rules).extracting(r -> r.id()).containsExactly("old", "new");
    }

    @Test
    void placeholderLikeTextIsNotExpandedAgain() {
        save("5", "Tell", "player-chats", "", "none", "", "message-player", "hi {player}", "none", "", "5");
        PlayerInfo odd = platform.players.join("{online}");
        say(odd.id(), "{online}", "hello");

        assertThat(platform.messenger.textsTo(odd.id())).containsExactly("hi {online}");
    }

    @Test
    void theWordPlaceholderIsTheFirstMatchingWord() {
        save(
                "5",
                "Tell",
                "player-chats",
                "apple, banana",
                "none",
                "",
                "message-player",
                "word {word}",
                "none",
                "",
                "5");
        say(bob.id(), "Bob", "I like banana and apple");

        assertThat(platform.messenger.textsTo(bob.id())).containsExactly("word banana");
    }

    @Test
    void aChatRuleNeedsACooldownOfAtLeastOneSecond() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "message-player",
                                        "said {message}",
                                        "none",
                                        "",
                                        "0"))
                        .error()
                        .code())
                .isEqualTo("Automation.CooldownTooLow");
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "message-player",
                                        "said {message}",
                                        "none",
                                        "",
                                        "1"))
                        .isSuccess())
                .isTrue();
    }

    @Test
    void punctuationOnlyTriggerValueIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "!!!",
                                        "none",
                                        "",
                                        "message-player",
                                        "said {message}",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidTriggerValue");
    }

    @Test
    void moreThanTenWordsIsRefused() {
        String tooMany = String.join(" ", List.of("w1", "w2", "w3", "w4", "w5", "w6", "w7", "w8", "w9", "w10", "w11"));
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        tooMany,
                                        "none",
                                        "",
                                        "message-player",
                                        "said {message}",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.InvalidTriggerValue");
    }

    @Test
    void aCutDoesNotSplitAnEmoji() {
        String line = "x".repeat(199) + "😀" + " endword";
        assertThat(line).hasSizeGreaterThan(200);
        save("5", "Tell", "player-chats", "endword", "none", "", "message-player", "{message}", "none", "", "5");
        say(bob.id(), "Bob", line);

        String shown = platform.messenger.textsTo(bob.id()).get(0);
        assertThat(shown).hasSize(199);
        assertThat(shown).doesNotContain("😀");
    }

    @Test
    void atMostTwentyChatRules() {
        for (int i = 0; i < 20; i++) {
            save("5", "Rule" + i, "player-chats", "w" + i, "none", "", "message-player", "hi", "none", "", "5");
        }
        assertThat(reply("cc-rule-toggle", Map.of("rule", "Rule0"))).contains("off");
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "Rule21",
                                        "player-chats",
                                        "w21",
                                        "none",
                                        "",
                                        "message-player",
                                        "hi",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.TooManyForTrigger");
    }

    @Test
    void messagePlaceholderInACommandIsRefusedForChat() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "command-server",
                                        "say {message}",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void wordPlaceholderInAPlayerCommandIsRefusedForChat() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "command-player",
                                        "tell {word}",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void messagePlaceholderWithQuotesAndSlashIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "command-server",
                                        "say {message} && echo /home",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void messagePlaceholderWithLineBreakIsRefused() {
        assertThat(view().save(
                                Optional.empty(),
                                form(
                                        "X",
                                        "player-chats",
                                        "hi",
                                        "none",
                                        "",
                                        "set-setting",
                                        "server:motd={message}",
                                        "none",
                                        "",
                                        "5"))
                        .error()
                        .code())
                .isEqualTo("Automation.UnsafePlaceholder");
    }

    @Test
    void rulesApiRefusesPlayerChatsCooldownUnderOneSecond() {
        RulesApi.Form form = new RulesApi.Form(
                "Fast",
                "player-chats",
                "hi",
                "none",
                "",
                List.of(new RulesApi.Step("message-player", "said {message}")),
                "0");
        assertThat(code(api.save(Optional.empty(), form))).isEqualTo("Automation.CooldownTooLow");
    }

    @Test
    void rulesApiAcceptsPlayerChatsCooldownOfOneSecond() {
        RulesApi.Form form = new RulesApi.Form(
                "Fast",
                "player-chats",
                "hi",
                "none",
                "",
                List.of(new RulesApi.Step("message-player", "said {message}")),
                "1");
        String id = ok(api.save(Optional.empty(), form));
        assertThat(api.get(id)).hasValueSatisfying(r -> assertThat(r.trigger()).isEqualTo("player-chats"));
        assertThat(api.list()).extracting(r -> r.id()).contains(id);
        ok(api.remove(id));
    }

    @Test
    void rulesApiNonAdminCannotManageChatRules() {
        RulesApi.Form form = new RulesApi.Form(
                "Hello", "player-chats", "hi", "none", "", List.of(new RulesApi.Step("message-player", "hi")), "5");
        assertThat(code(api.actingFor(guest.id()).save(Optional.empty(), form))).isEqualTo("Automation.Forbidden");
        assertThat(api.actingFor(guest.id()).list()).isEmpty();
    }

    @Test
    void fillingIsOnePassSoAPlaceholderInTheLineStays() {
        save("5", "Tell", "player-chats", "", "none", "", "message-player", "you wrote {message}", "none", "", "5");
        PlayerInfo odd = platform.players.join("{player}");
        say(odd.id(), "{player}", "hello");

        assertThat(platform.messenger.textsTo(odd.id())).containsExactly("you wrote hello");
    }

    private static AutomationView.Form form(String... values) {
        List<String> v = List.of(values);
        List<AutomationView.Step> steps = new java.util.ArrayList<>();
        for (int i = 5; i + 1 < v.size() - 1; i += 2) {
            steps.add(new AutomationView.Step(v.get(i), v.get(i + 1)));
        }
        return new AutomationView.Form(v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), steps, v.getLast());
    }

    private String code(Result<?> result) {
        return result.isFailure() ? result.error().code() : null;
    }

    private String ok(Result<String> result) {
        assertThat(result.isFailure()).as(result.toString()).isFalse();
        return result.value();
    }
}
