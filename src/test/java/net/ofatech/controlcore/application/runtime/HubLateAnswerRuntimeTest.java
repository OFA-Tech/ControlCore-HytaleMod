package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubApi;
import net.ofatech.controlcore.application.hub.HomePage;
import net.ofatech.controlcore.application.hub.HubPages;
import net.ofatech.controlcore.application.hub.HubSession;
import net.ofatech.controlcore.application.hub.HubSessions;
import net.ofatech.controlcore.application.hub.ProfileFactsService;
import net.ofatech.controlcore.application.settings.SettingsPermissions;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView.View;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubLateAnswerRuntimeTest extends RuntimeTestBase {

    private static final String CLAN = "vampires:clan";
    private static final Text TEXT = Text.of("Save");

    private final Deque<CompletableFuture<HubReply>> answers = new ArrayDeque<>();
    private List<HubElement> elements =
            List.of(Buttons.of("row", HubButton.of("save", TEXT), HubButton.of("load", TEXT)));
    private final CompletableFuture<HubReply> answer = new CompletableFuture<>();
    private final AtomicInteger calls = new AtomicInteger();
    private HubReply waiting = HubReply.of(Text.of("Saving..."));
    private boolean throwsAfterLater;
    private boolean answersNow;
    private PlayerId actingFor;
    private CompletableFuture<HubReply> second;
    private PlayerInfo player;
    private boolean copiesClick;
    private final AtomicInteger builds = new AtomicInteger();
    private HubPages pages;
    private Subscription registration;
    private HubSession session;

    @BeforeEach
    void open() {
        runtime.setup();
        runtime.start();
        pages = (HubPages) ControlCoreApi.get().hub().pages();
        player = platform.players.join("Guest");
        registration = pages.register(
                "vampires",
                0,
                HubPage.of(CLAN, TEXT, who -> {
                            builds.incrementAndGet();
                            return elements;
                        })
                        .onClick(click -> {
                            calls.incrementAndGet();
                            if (answersNow) {
                                return waiting;
                            }
                            HubApi hub = ControlCoreApi.get().hub();
                            (actingFor == null ? hub : hub.actingFor(actingFor))
                                    .later(
                                            copiesClick ? HubClick.of(player.id(), CLAN, "save") : click,
                                            answers.isEmpty() ? answer : answers.pop());
                            if (second != null) {
                                ControlCoreApi.get().hub().later(click, second);
                            }
                            if (throwsAfterLater) {
                                throw new IllegalStateException("boom");
                            }
                            return waiting;
                        }));
        session = sessionFor(player);
        session.open(CLAN);
        pages.later().showing(player.id(), CLAN);
    }

    @Test
    void theAnswerIsShownOnThePageThatIsStillOpen() {
        assertThat(press().notice()).isEqualTo("Saving...");

        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(session.current().notice()).isEqualTo("Saved");
    }

    @Test
    void anEmptyWaitingNoticeSaysWorking() {
        waiting = HubReply.of(Text.of(""));

        assertThat(press().notice()).isEqualTo("Working...");
    }

    @Test
    void asecondPressWhileWaitingDoesNotCallTheModAgain() {
        press();

        assertThat(press().notice()).isEqualTo("Still working on that.");
        assertThat(calls).hasValue(1);
    }

    @Test
    void aHandlerThatThrowsAfterLaterLeavesTheButtonUsable() {
        throwsAfterLater = true;
        press();

        View again = press();

        assertThat(calls).hasValue(2);
        assertThat(again.notice()).isNotEqualTo("Still working on that.");
        answer.complete(HubReply.of(Text.of("Saved")));
        assertThat(session.current().notice()).isNotEqualTo("Saved");
    }

    @Test
    void aModActingForSomeoneElseCannotAnswerTheirClick() {
        actingFor = platform.players.join("Other").id();
        platform.deniedNodesFor.put(actingFor, List.of(SettingsPermissions.ADMIN, "admin"));

        assertThat(press().notice()).isEqualTo("Saving...");
        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(session.pending("save")).isFalse();
        assertThat(session.current().notice()).isNotEqualTo("Saved");
    }

    @Test
    void theAnswerGoesToChatWhenThePlayerIsElsewhere() {
        press();
        pages.later().showing(player.id(), "");

        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(platform.messenger.textsTo(player.id())).containsExactly("Saved");
    }

    @Test
    void theAnswerIsDroppedWhenThePlayerLeft() {
        press();
        service(HubSessions.class).forget(player.id());

        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(platform.messenger.textsTo(player.id())).isEmpty();
        assertThat(session.current().notice()).isEmpty();
    }

    @Test
    void afterThirtySecondsTheButtonWorksAndALateAnswerStillArrives() {
        press();

        platform.scheduler.entries.stream()
                .filter(entry -> entry.delay.equals(Duration.ofSeconds(30)))
                .forEach(entry -> entry.work.run());

        assertThat(session.pending("save")).isFalse();
        assertThat(session.current().notice()).isEqualTo("No answer yet. Check before you try again.");
        answer.complete(HubReply.of(Text.of("Saved")));
        assertThat(session.current().notice()).isEqualTo("Saved");
    }

    @Test
    void aFailedStageShowsTheUsualFailureAndFreesTheButton() {
        press();

        answer.completeExceptionally(new IllegalStateException("secret typed text"));

        assertThat(session.current().notice()).contains("has a problem with this page");
        assertThat(session.pending("save")).isFalse();
    }

    @Test
    void aPageTakenBackByItsModDropsTheWait() {
        press();

        registration.close();
        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(session.pending("save")).isFalse();
        assertThat(platform.messenger.textsTo(player.id())).isEmpty();
    }

    @Test
    void laterOutsideAHandlerDoesNothing() {
        ControlCoreApi.get().hub().later(HubClick.of(player.id(), CLAN, "save"), answer);

        assertThat(session.pending("save")).isFalse();
    }

    @Test
    void theAnswerMayArriveOnAnotherThread() throws InterruptedException {
        press();

        Thread other = new Thread(() -> answer.complete(HubReply.of(Text.of("Saved"))));
        other.start();
        other.join();

        assertThat(platform.controlPanel.refreshed).contains(player.id());
        assertThat(session.current().notice()).isEqualTo("Saved");
    }

    @Test
    void goingToAModPageDoesNotBuildIt() {
        AtomicInteger built = new AtomicInteger();
        pages.register("vampires", 0, HubPage.of("vampires:other", TEXT, who -> {
            built.incrementAndGet();
            return elements;
        }));

        assertThat(session.go("vampires:other")).isTrue();
        assertThat(built).hasValue(0);
    }

    @Test
    void aSecondLaterForOneClickIsRefusedAndTheFirstStands() {
        second = new CompletableFuture<>();
        press();

        second.complete(HubReply.of(Text.of("Other")));
        assertThat(session.pending("save")).isTrue();
        answer.complete(HubReply.of(Text.of("Saved")));
        assertThat(session.current().notice()).isEqualTo("Saved");
    }

    @Test
    void twoAnswersBeforeOneRedrawShowBothNotices() {
        CompletableFuture<HubReply> other = new CompletableFuture<>();
        press();
        answers.add(other);
        session.click(CLAN, "", "load", Optional.empty());

        answer.complete(HubReply.of(Text.of("Could not save.")));
        other.complete(HubReply.of(Text.of("Loaded.")));

        assertThat(session.current().notice()).isEqualTo("Could not save. Loaded.");
    }

    @Test
    void anAnswerNotYetDrawnGoesToChatWhenThePageChanges() {
        press();
        answer.complete(HubReply.of(Text.of("Could not save.")));

        pages.later().showing(player.id(), "vampires:other");

        assertThat(platform.messenger.textsTo(player.id())).containsExactly("Could not save.");
        pages.later().showing(player.id(), CLAN);
        assertThat(session.current().notice()).isEmpty();
    }

    @Test
    void oneAnswerDoesNotReachAnotherPlayer() {
        press();
        PlayerInfo other = platform.players.join("Other");
        HubSession second = sessionFor(other);

        assertThat(second.pending("save")).isFalse();
        answer.complete(HubReply.of(Text.of("Saved")));

        assertThat(second.current().notice()).isEmpty();
        assertThat(platform.messenger.textsTo(other.id())).isEmpty();
        assertThat(session.current().notice()).isEqualTo("Saved");
    }

    @Test
    void aDangerousButtonWaitsOnlyAfterTheSecondPress() {
        elements = List.of(Buttons.of("row", HubButton.of("save", TEXT).dangerous()));

        press();
        assertThat(calls).hasValue(0);
        assertThat(session.pending("save")).isFalse();

        assertThat(press().notice()).isEqualTo("Saving...");
        assertThat(session.pending("save")).isTrue();
    }

    private HubSession sessionFor(PlayerInfo who) {
        HubSession made = new HubSession(
                who.id(),
                pages,
                (HomePage) ControlCoreApi.get().hub().home(),
                (ProfileFactsService) ControlCoreApi.get().hub().profile(),
                null,
                null,
                null,
                null,
                null,
                tab -> false,
                ControlCoreApi.get().settings(),
                TestTexts.english(),
                new EventPublisher() {
                    @Override
                    public <E extends DomainEvent> E publish(E event) {
                        return event;
                    }
                });
        made.open(CLAN);
        return made;
    }

    @Test
    void anExtensionButtonCanAnswerLater() {
        ControlCoreApi.get()
                .hub()
                .extensions()
                .register(
                        "wolves",
                        0,
                        HubExtension.of("wolves:change", CLAN)
                                .replacing("row", Buttons.of("row", HubButton.of("feed", TEXT)))
                                .onClick(this::answerLater));

        session.click(CLAN, "", "feed", Optional.empty());

        assertThat(session.pending("feed")).isTrue();
        answer.complete(HubReply.of(Text.of("Fed")));
        assertThat(session.current().notice()).isEqualTo("Fed");
    }

    @Test
    void aHomeCardButtonCanAnswerLater() {
        ControlCoreApi.get()
                .hub()
                .home()
                .register(
                        "wolves",
                        0,
                        HomeCard.of(
                                        "wolves:moon",
                                        who -> Card.of("moon", TEXT, TEXT).withButton(HubButton.of("howl", TEXT)))
                                .onClick(this::answerLater));
        String home = "controlcore:home";
        session.open(home);
        pages.later().showing(player.id(), home);
        String button = session.current().elements().stream()
                .flatMap(element -> element instanceof HubElement.CardGrid grid
                        ? grid.cards().stream()
                        : element instanceof Card card ? Stream.of(card) : Stream.empty())
                .flatMap(card -> card.button().stream())
                .map(HubButton::id)
                .filter(id -> id.contains("howl"))
                .findFirst()
                .orElseThrow();

        session.click(home, "", button, Optional.empty());

        assertThat(session.pending(button)).isTrue();
        answer.complete(HubReply.of(Text.of("Howled")));
        assertThat(session.current().notice()).isEqualTo("Howled");
    }

    @Test
    void laterWithACopyOfTheClickIsRefused() {
        copiesClick = true;
        press();

        assertThat(session.pending("save")).isFalse();
    }

    private HubReply answerLater(HubClick click) {
        ControlCoreApi.get().hub().later(click, answer);
        return waiting;
    }

    @Test
    void typedTextSurvivesARedrawAndIsCutToTheFieldsLength() {
        elements = form("old");
        session.current();

        session.typed(CLAN, "", "name", "Nightwalkers and more");

        assertThat(shownName()).isEqualTo("Nightwalke");
    }

    @Test
    void typingDoesNotRunThePageBuilder() {
        elements = form("old");
        session.current();
        int drawn = builds.get();

        session.typed(CLAN, "", "name", "m");
        session.typed(CLAN, "", "name", "mi");

        assertThat(builds).hasValue(drawn);
    }

    @Test
    void aValueTheModChangedWinsOverTypedText() {
        elements = form("old");
        session.current();
        session.typed(CLAN, "", "name", "mine");

        elements = form("theirs");

        assertThat(shownName()).isEqualTo("theirs");
    }

    @Test
    void typedTextIsDroppedOnLeavingThePage() {
        elements = form("old");
        session.current();
        session.typed(CLAN, "", "name", "mine");

        session.open("controlcore:home");
        session.open(CLAN);

        assertThat(shownName()).isEqualTo("old");
    }

    @Test
    void textSentFromAnotherPageIsIgnored() {
        elements = form("old");
        session.current();

        session.typed("vampires:other", "", "name", "mine");

        assertThat(shownName()).isEqualTo("old");
    }

    @Test
    void aFieldsTextIsKeptUntilItsOwnAnswerIsShown() {
        elements = form("old");
        session.current();
        session.typed(CLAN, "", "name", "mine");

        session.click(CLAN, "", "name", Optional.of("mine"));
        assertThat(shownName()).isEqualTo("mine");

        answer.complete(HubReply.of(Text.of("Saved")));
        assertThat(shownName()).isEqualTo("old");
    }

    @Test
    void aRefusingReplyKeepsTheTypedText() {
        answersNow = true;
        waiting = HubReply.refused(Text.of("Name taken"));
        elements = form("old");
        session.current();
        session.typed(CLAN, "", "name", "mine");

        session.click(CLAN, "", "name", Optional.of("mine"));

        assertThat(shownName()).isEqualTo("mine");
        assertThat(waiting.opening(CLAN).refused()).isTrue();
    }

    @Test
    void aRefusingLateAnswerKeepsTheTypedText() {
        elements = form("old");
        session.current();
        session.typed(CLAN, "", "name", "mine");
        session.click(CLAN, "", "name", Optional.of("mine"));

        answer.complete(HubReply.refused(Text.of("Could not save")));

        assertThat(shownName()).isEqualTo("mine");
    }

    private List<HubElement> form(String value) {
        return List.of(HubElement.Field.of("name", TEXT, value, 10));
    }

    private String shownName() {
        return ((HubElement.Field) session.current().elements().getFirst()).value();
    }

    private View press() {
        return session.click(CLAN, "", "save", Optional.empty()).orElseThrow();
    }
}
