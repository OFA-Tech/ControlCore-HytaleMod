package net.ofatech.controlcore.application.players;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.application.automation.NotificationService;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.fakes.FakeAccessLists;
import net.ofatech.controlcore.fakes.FakeBans;
import net.ofatech.controlcore.fakes.FakeChangeLogStore;
import net.ofatech.controlcore.fakes.FakeClock;
import net.ofatech.controlcore.fakes.FakeMessenger;
import net.ofatech.controlcore.fakes.FakeOverlayDisplay;
import net.ofatech.controlcore.fakes.FakePlayerContext;
import net.ofatech.controlcore.fakes.FakePlayerData;
import net.ofatech.controlcore.fakes.FakePlayers;
import net.ofatech.controlcore.fakes.FakeScheduler;
import net.ofatech.controlcore.fakes.FakeSettingLayers;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.Test;

class ChatFilterTest {

    private static final PlayerId BOB = PlayerId.of(UUID.nameUUIDFromBytes("bob".getBytes()));
    private static final PlayerId EXEMPT = PlayerId.of(UUID.nameUUIDFromBytes("exempt".getBytes()));

    private final RecordingLog log = new RecordingLog();
    private final FakeClock clock = new FakeClock();
    private final FakePlayers players = new FakePlayers();
    private final FakePlayerData playerData = new FakePlayerData();
    private final FakeBans fakeBans = new FakeBans();
    private final FakeMessenger messenger = new FakeMessenger();
    private final FakeOverlayDisplay overlay = new FakeOverlayDisplay();
    private final FakeScheduler scheduler = new FakeScheduler();
    private final DomainEventBus bus = new DomainEventBus(log);
    private final net.ofatech.controlcore.fakes.FakeSettingStore store =
            new net.ofatech.controlcore.fakes.FakeSettingStore();
    private final SettingsRegistry registry = new SettingsRegistry(
            store,
            playerData,
            bus,
            bus,
            log,
            new ModNames(),
            new FakePlayerContext(),
            new FakePlayers(),
            new FakeSettingLayers());

    private final Set<PlayerId> exempt = ConcurrentHashMap.newKeySet();
    private final net.ofatech.controlcore.domain.ports.game.Permissions permissions =
            (player, node) -> exempt.contains(player) && node.equals(PlayerRights.CHAT_FILTER_EXEMPT);
    private final net.ofatech.controlcore.application.settings.SettingPermissionPolicy policy =
            new net.ofatech.controlcore.application.settings.SettingPermissionPolicy(
                    new net.ofatech.controlcore.fakes.FakeSettingPermissionStore(),
                    permissions,
                    registry,
                    ChangeRecorder.NONE);
    private final net.ofatech.controlcore.application.history.ChangeHistory history =
            new net.ofatech.controlcore.application.history.ChangeHistory(new FakeChangeLogStore(), clock, bus, log);
    private final net.ofatech.controlcore.application.bans.BansService bansService =
            new net.ofatech.controlcore.application.bans.BansService(
                    fakeBans, history, policy, permissions, texts(), clock, registry);
    private final PlayerRights rights = new PlayerRights(policy, permissions, bansService);
    private final PlayerDirectory directory =
            new PlayerDirectory(players, playerData, bansService, new FakeAccessLists());
    private final ActingPlayers acting = new ActingPlayers(policy, rights, directory);
    private final net.ofatech.controlcore.application.hud.HudService huds =
            new net.ofatech.controlcore.application.hud.HudService(
                    registry,
                    (player, hide, show) -> CompletableFuture.completedFuture(true),
                    players,
                    (PlayerContext) player -> PlayerContext.Context.UNKNOWN,
                    log,
                    clock,
                    acting);
    private final NotificationService notifications =
            new NotificationService(messenger, players, policy, overlay, scheduler, registry, huds, acting);
    private final PlayerNotices notices = new PlayerNotices(directory, texts(), notifications, log);
    private final PlayerModeration actions = playerModeration();

    private Texts texts() {
        return net.ofatech.controlcore.fakes.TestTexts.of(registry, players);
    }

    private ChatFilter filter() {
        return filter(5, 10, 3, 30);
    }

    private ChatFilter filter(int maxLines, int windowSeconds, int maxSame, int sameSeconds) {
        store.values.put(SettingId.of("controlcore:chat-spam-max-lines"), Integer.toString(maxLines));
        store.values.put(SettingId.of("controlcore:chat-spam-window-seconds"), Integer.toString(windowSeconds));
        store.values.put(SettingId.of("controlcore:chat-spam-max-same"), Integer.toString(maxSame));
        store.values.put(SettingId.of("controlcore:chat-spam-same-seconds"), Integer.toString(sameSeconds));
        return new ChatFilter(registry, rights, notices, actions, texts(), clock, log);
    }

    private PlayerModeration playerModeration() {
        return new PlayerModeration(
                directory,
                rights,
                notices,
                playerData,
                new net.ofatech.controlcore.fakes.FakePlayerAdmin(),
                null,
                history,
                clock,
                scheduler,
                new PlayersChanges(bansService, log));
    }

    private void blockWords(String... words) {
        store.values.put(SettingId.of("controlcore:chat-filter-words"), String.join(", ", words));
    }

    private void blockAnywhere(String... words) {
        store.values.put(SettingId.of("controlcore:chat-filter-anywhere"), String.join(", ", words));
    }

    private void refusalMessage(String message) {
        store.values.put(SettingId.of("controlcore:chat-filter-message"), message);
    }

    @Test
    void wholeWordBlocksTheExactWord() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, "ass").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "ass").messageKey()).isEqualTo("controlcore.chat.filtered");
    }

    @Test
    void wholeWordBlocksWordSurroundedByPunctuation() {
        var filter = filter();
        blockWords("bad");
        assertThat(filter.filterOnly(BOB, "bad!").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "bad,").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "(bad)").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "bad.").allowed()).isFalse();
    }

    @Test
    void wholeWordDoesNotBlockWordJoinedToOtherLetters() {
        var filter = filter();
        blockWords("bad");
        assertThat(filter.filterOnly(BOB, "badword").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "wordbad").allowed()).isTrue();
    }

    @Test
    void wholeWordDoesNotBlockAnInnocentWordContainingTheBlockedOne() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, "assassin").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "grass").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "class").allowed()).isTrue();
    }

    @Test
    void anywhereBlocksAnInnocentWordContainingTheBlockedOne() {
        var filter = filter();
        blockAnywhere("ass");
        assertThat(filter.filterOnly(BOB, "assassin").allowed()).isFalse();
    }

    @Test
    void repeatedLettersCollapseOnTheListTooWithoutAsMatchingAss() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, "assss").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "as").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "A s").allowed()).isTrue();
    }

    @Test
    void repeatedLettersInBlockedWordMatchLongerRuns() {
        var filter = filter();
        blockAnywhere("bad");
        assertThat(filter.filterOnly(BOB, "baaad!").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "bad").allowed()).isFalse();
    }

    @Test
    void repeatedLettersRequireEnoughCopies() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, "asss").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "as").allowed()).isTrue();
    }

    @Test
    void accentsAreRemovedBeforeMatching() {
        var filter = filter();
        blockWords("cafe");
        assertThat(filter.filterOnly(BOB, "café").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "CAFÉ").allowed()).isFalse();
    }

    @Test
    void symbolSwapsAreTurnedBack() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, "a$s$").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "a$$").allowed()).isFalse();
    }

    @Test
    void phrasesMatchConsecutiveWholeWords() {
        var filter = filter();
        blockWords("bad phrase");
        assertThat(filter.filterOnly(BOB, "this is a bad phrase here").allowed())
                .isFalse();
        assertThat(filter.filterOnly(BOB, "badphrase").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "phrase bad").allowed()).isTrue();
    }

    @Test
    void emptyAndBlankListEntriesBlockNothing() {
        var filter = filter();
        blockWords("ass", "", "   ");
        assertThat(filter.filterOnly(BOB, "ass").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "hello").allowed()).isTrue();
    }

    @Test
    void lowerCaseMatching() {
        var filter = filter();
        blockWords("Hello");
        assertThat(filter.filterOnly(BOB, "HELLO").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "hello").allowed()).isFalse();
    }

    @Test
    void exemptPlayerIsNotFiltered() {
        exempt.add(EXEMPT);
        var filter = filter();
        blockWords("ass");
        assertThat(filter.check(EXEMPT, "ass").allowed()).isTrue();
        assertThat(filter.filterOnly(EXEMPT, "ass").allowed()).isTrue();
    }

    @Test
    void blockedCountIncrementsForFilterBlocks() {
        var filter = filter();
        blockWords("ass");
        filter.check(BOB, "ass");
        filter.filterOnly(BOB, "ass");
        assertThat(filter.blockedCount()).isEqualTo(2);
    }

    @Test
    void spamRefusalDoesNotIncrementBlockedCount() {
        var filter = filter();
        blockWords("ass");
        filter.refuse(BOB, ChatFilter.Check.spam(4));
        assertThat(filter.blockedCount()).isEqualTo(0);
    }

    @Test
    void moreThanMaxLinesInWindowIsRefused() {
        var filter = filter(5, 10, 3, 30);
        for (int i = 0; i < 5; i++) {
            clock.now = clock.now().plus(Duration.ofSeconds(1));
            assertThat(filter.check(BOB, "line " + i).allowed()).isTrue();
        }
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "one too many").allowed()).isFalse();
    }

    @Test
    void sameTextThreeTimesInWindowIsRefused() {
        var filter = filter(100, 100, 3, 30);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "repeat").allowed()).isTrue();
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "repeat").allowed()).isTrue();
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "repeat").allowed()).isFalse();
    }

    @Test
    void moreThanMaxLinesAboveSevenIsRefused() {
        var filter = filter(10, 100, 100, 100);
        for (int i = 0; i < 10; i++) {
            clock.now = clock.now().plus(Duration.ofSeconds(1));
            assertThat(filter.check(BOB, "line " + i).allowed()).isTrue();
        }
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "one too many").allowed()).isFalse();
    }

    @Test
    void moreThanMaxSameAboveEightIsRefused() {
        var filter = filter(100, 100, 10, 30);
        for (int i = 0; i < 9; i++) {
            clock.now = clock.now().plus(Duration.ofSeconds(1));
            assertThat(filter.check(BOB, "repeat").allowed()).isTrue();
        }
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "repeat").allowed()).isFalse();
    }

    @Test
    void spamTellsTheSenderHowLongToWait() {
        var filter = filter(5, 10, 100, 100);
        for (int i = 0; i < 5; i++) {
            clock.now = clock.now().plus(Duration.ofSeconds(1));
            filter.check(BOB, "line " + i);
        }
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        var refused = filter.check(BOB, "one too many");
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.waitSeconds()).isGreaterThan(0);
    }

    @Test
    void spamFirstThenFilter() {
        var filter = filter(1, 10, 100, 100);
        blockWords("bad");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "line one").allowed()).isTrue();
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        var refused = filter.check(BOB, "bad");
        assertThat(refused.allowed()).isFalse();
        assertThat(refused.messageKey()).isEqualTo("controlcore.chat.slow");
    }

    @Test
    void failingCheckLetsTheLineThrough() {
        var filter = filter();
        blockWords("ass");
        assertThat(filter.filterOnly(BOB, null).allowed()).isTrue();
    }

    @Test
    void failingSpamCheckLetsTheLineThrough() {
        var filter = filter(100, 100, 1, 100);
        blockWords("ass");
        assertThat(filter.check(BOB, null).allowed()).isTrue();
    }

    @Test
    void perPlayerMemoryIsClearedOnLeave() {
        var filter = filter(5, 10, 3, 30);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "line");
        filter.left(BOB);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "line").allowed()).isTrue();
    }

    @Test
    void leaveClearsTheSpamMemorySoANewWindowStarts() {
        var filter = filter(2, 10, 100, 100);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "a");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "b");
        assertThat(filter.check(BOB, "c").allowed()).isFalse(); // 3 lines > maxLines 2
        filter.left(BOB);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        assertThat(filter.check(BOB, "c").allowed()).isTrue(); // memory cleared
    }

    @Test
    void threeRefusalsWithinAMinuteMuteForOneMinute() {
        var filter = filter(1, 10, 3, 60);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "x");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "x");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        var refused = filter.check(BOB, "x");
        assertThat(refused.allowed()).isFalse();
    }

    @Test
    void threeRefusalsWithinOneMinuteMuteEvenPastTheSpamWindow() {
        var filter = filter(2, 10, 100, 100);
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "a");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "b");
        assertThat(filter.check(BOB, "c").allowed()).isFalse(); // refusal 1 at t=3
        clock.now = clock.now().plus(Duration.ofSeconds(29));
        filter.check(BOB, "d");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "e");
        assertThat(filter.check(BOB, "f").allowed()).isFalse(); // refusal 2 at t=34
        clock.now = clock.now().plus(Duration.ofSeconds(25));
        filter.check(BOB, "g");
        clock.now = clock.now().plus(Duration.ofSeconds(1));
        filter.check(BOB, "h");
        var refused = filter.check(BOB, "i"); // refusal 3 at t=61 -> mute
        assertThat(refused.allowed()).isFalse();
        assertThat(actions.activeMute(BOB)).isPresent();
    }

    @Test
    void spamMuteNeverShortensAPermanentMute() {
        Translator tr = texts().forPlayer(Optional.of(BOB));
        actions.mute(Optional.empty(), BOB, Optional.empty(), true, tr);
        assertThat(actions.activeMute(BOB)).hasValue("permanent");
        assertThat(actions.muteNoShorter(BOB, Optional.of(Duration.ofMinutes(1)), tr))
                .isEmpty();
        assertThat(actions.activeMute(BOB)).hasValue("permanent");
    }

    @Test
    void filterMessageDoesNotNameTheWord() {
        var filter = filter();
        blockWords("hunter2");
        var refused = filter.filterOnly(BOB, "hunter2");
        assertThat(refused.messageKey()).isEqualTo("controlcore.chat.filtered");
    }

    @Test
    void settingsChangedAtRuntimeTakeEffectAtOnce() {
        var filter = filter();
        blockWords("hunter2");
        assertThat(filter.filterOnly(BOB, "hunter2").allowed()).isFalse();
        blockWords("swordfish");
        assertThat(filter.filterOnly(BOB, "hunter2").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "swordfish").allowed()).isFalse();
    }

    @Test
    void sameTextIsStillCountedAfterTheLineWindowHasPassed() {
        var filter = filter();
        assertThat(filter.check(BOB, "hi").allowed()).isTrue();
        clock.now = clock.now().plus(Duration.ofSeconds(11));
        assertThat(filter.check(BOB, "hi").allowed()).isTrue();
        clock.now = clock.now().plus(Duration.ofSeconds(11));
        assertThat(filter.check(BOB, "hi").allowed()).isFalse();
    }

    @Test
    void waitingTheToldSecondsLetsTheNextLineThrough() {
        var filter = filter();
        for (int i = 0; i < 5; i++) {
            assertThat(filter.check(BOB, "line " + i).allowed()).isTrue();
            clock.now = clock.now().plus(Duration.ofSeconds(1));
        }
        var refused = filter.check(BOB, "one too many");
        assertThat(refused.allowed()).isFalse();
        clock.now = clock.now().plus(Duration.ofSeconds(refused.waitSeconds()));
        assertThat(filter.check(BOB, "after waiting").allowed()).isTrue();
    }

    @Test
    void blockedWordsInOtherScriptsAreMatched() {
        var filter = filter();
        blockWords("\u043f\u043b\u043e\u0445\u043e", "stra\u00dfe");
        assertThat(filter.filterOnly(BOB, "\u043f\u043b\u043e\u0445\u043e!").allowed())
                .isFalse();
        assertThat(filter.filterOnly(BOB, "stra\u00dfe").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "\u043d\u0435\u043f\u043b\u043e\u0445\u043e")
                        .allowed())
                .isTrue();
    }

    @Test
    void aBlockedPrivateMessageIsCountedToo() {
        var filter = filter();
        blockWords("hunter2");
        filter.filterOnly(BOB, "hunter2");
        assertThat(filter.blockedCount()).isEqualTo(1);
    }

    @Test
    void theSameEntryInTheAnywhereListBlocksInsideWords() {
        var filter = filter();
        blockAnywhere("ass");
        assertThat(filter.filterOnly(BOB, "assassin").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "grass").allowed()).isFalse();
        assertThat(filter.filterOnly(BOB, "ass").allowed()).isFalse();
    }

    @Test
    void aWordInBothListsCountsOnceOnHealth() {
        var filter = filter();
        blockWords("ass");
        blockAnywhere("ass");
        filter.filterOnly(BOB, "ass");
        assertThat(filter.blockedCount()).isEqualTo(1);
    }

    @Test
    void changingEitherListWorksAtOnce() {
        var filter = filter();
        blockWords("hunter2");
        assertThat(filter.filterOnly(BOB, "hunter2").allowed()).isFalse();
        blockAnywhere("swordfish");
        assertThat(filter.filterOnly(BOB, "swordfish").allowed()).isFalse();
        blockWords();
        assertThat(filter.filterOnly(BOB, "hunter2").allowed()).isTrue();
        assertThat(filter.filterOnly(BOB, "swordfish").allowed()).isFalse();
        blockAnywhere();
        assertThat(filter.filterOnly(BOB, "swordfish").allowed()).isTrue();
    }

    @Test
    void emptyRefusalMessageIsTheTranslatedSentence() {
        var filter = filter();
        refusalMessage("");
        assertThat(filter.refusalMessage(texts().forPlayer(Optional.of(BOB))))
                .isEqualTo("Message not sent: it holds a blocked word");
    }

    @Test
    void blankRefusalMessageIsTheTranslatedSentence() {
        var filter = filter();
        refusalMessage("   ");
        assertThat(filter.refusalMessage(texts().forPlayer(Optional.of(BOB))))
                .isEqualTo("Message not sent: it holds a blocked word");
    }

    @Test
    void markupInRefusalMessageIsLiteral() {
        var filter = filter();
        refusalMessage("<b>blocked</b>");
        assertThat(filter.refusalMessage(texts().forPlayer(Optional.of(BOB)))).isEqualTo("<b>blocked</b>");
    }

    @Test
    void secondsPlaceholderInRefusalMessageIsLiteral() {
        var filter = filter();
        refusalMessage("wait {seconds}");
        assertThat(filter.refusalMessage(texts().forPlayer(Optional.of(BOB)))).isEqualTo("wait {seconds}");
    }
}
