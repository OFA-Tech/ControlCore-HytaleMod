package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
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
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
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

    private final List<HubElement> elements = List.of(Buttons.of("row", HubButton.of("save", TEXT)));
    private final CompletableFuture<HubReply> answer = new CompletableFuture<>();
    private final AtomicInteger calls = new AtomicInteger();
    private HubReply waiting = HubReply.of(Text.of("Saving..."));
    private boolean throwsAfterLater;
    private PlayerId actingFor;
    private CompletableFuture<HubReply> second;
    private PlayerInfo player;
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
                "vampires", 0, HubPage.of(CLAN, TEXT, who -> elements).onClick(click -> {
                    calls.incrementAndGet();
                    HubApi hub = ControlCoreApi.get().hub();
                    (actingFor == null ? hub : hub.actingFor(actingFor)).later(click, answer);
                    if (second != null) {
                        ControlCoreApi.get().hub().later(click, second);
                    }
                    if (throwsAfterLater) {
                        throw new IllegalStateException("boom");
                    }
                    return waiting;
                }));
        session = new HubSession(
                player.id(),
                pages,
                (HomePage) ControlCoreApi.get().hub().home(),
                (ProfileFactsService) ControlCoreApi.get().hub().profile(),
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

    private View press() {
        return session.click(CLAN, "", "save", Optional.empty()).orElseThrow();
    }
}
