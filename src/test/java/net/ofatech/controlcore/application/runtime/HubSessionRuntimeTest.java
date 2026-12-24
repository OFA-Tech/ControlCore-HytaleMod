package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.hub.HubPages;
import net.ofatech.controlcore.application.hub.HubSession;
import net.ofatech.controlcore.application.hub.HubSession.View;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Dropdown;
import net.ofatech.controlcore.domain.model.hub.HubElement.Field;
import net.ofatech.controlcore.domain.model.hub.HubElement.Slider;
import net.ofatech.controlcore.domain.model.hub.HubElement.Toggle;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubSessionRuntimeTest extends RuntimeTestBase {

    private static final String CLAN = "vampires:clan";
    private static final Text TEXT = Text.of("Feed");
    private static final Optional<String> PRESS = Optional.empty();
    private static final String GONE = "That is no longer available.";

    private final List<HubClick> clicks = new ArrayList<>();
    private final List<Object> events = new ArrayList<>();
    private List<HubElement> elements = List.of(Buttons.of("row", HubButton.of("feed", TEXT)));
    private HubReply reply = HubReply.of(Text.of("Fed"));
    private boolean allowed = true;

    private PlayerInfo player;
    private HubPages pages;
    private HubSession session;

    @BeforeEach
    void open() {
        runtime.setup();
        runtime.start();
        pages = (HubPages) ControlCoreApi.get().hub().pages();
        player = platform.players.join("Guest");
        pages.register(
                "vampires",
                0,
                HubPage.of(CLAN, TEXT, who -> elements).onlyFor(who -> allowed).onClick(click -> {
                    clicks.add(click);
                    return reply;
                }));
        session = new HubSession(player.id(), pages, TestTexts.english(), new EventPublisher() {
            @Override
            public <E extends DomainEvent> E publish(E event) {
                events.add(event);
                return event;
            }
        });
        session.open(CLAN);
    }

    @Test
    void aClickRunsThePagesCodeOnceAndShowsItsNotice() {
        View view = session.click("feed", PRESS);

        assertThat(clicks).containsExactly(HubClick.of(player.id(), CLAN, "feed"));
        assertThat(view.notice()).isEqualTo("Fed");
        assertThat(view.pageId()).isEqualTo(CLAN);
        assertThat(events).containsExactly(new HubButtonPressed(player.id(), CLAN, "feed"));
    }

    @Test
    void aButtonThatIsGoneByNowDoesNothing() {
        elements = List.of();

        assertThat(session.click("feed", PRESS).notice()).isEqualTo(GONE);
        assertNothingRan();
    }

    @Test
    void aPlayerWhoLostTheRightGetsTheSameAnswerAndThePageCloses() {
        allowed = false;

        View view = session.click("feed", PRESS);

        assertThat(view.notice()).isEqualTo(GONE);
        assertThat(view.closed()).isTrue();
        assertThat(view.elements()).isEmpty();
        assertNothingRan();
    }

    @Test
    void aPageAnAdminHidMeanwhileTakesNoClicks() {
        pages.setEnabled(CLAN, false);

        assertThat(session.click("feed", PRESS).closed()).isTrue();
        assertNothingRan();
    }

    @Test
    void anUnavailableButtonGivesItsReason() {
        elements = List.of(Buttons.of("row", HubButton.of("feed", TEXT).unavailable(Text.of("Not hungry"))));

        assertThat(session.click("feed", PRESS).notice()).isEqualTo("Not hungry");
        assertNothingRan();
    }

    @Test
    void aDangerButtonNeedsTwoPressesInARow() {
        elements = List.of(
                Buttons.of("row", HubButton.of("leave", Text.of("Leave")).dangerous(), HubButton.of("feed", TEXT)));

        assertThat(session.click("leave", PRESS).notice()).isEqualTo("Press Leave again to confirm.");
        assertNothingRan();
        session.open(CLAN);
        session.click("leave", PRESS);
        assertNothingRan();
        session.click("feed", PRESS);
        session.click("leave", PRESS);
        assertThat(clicks).extracting(HubClick::elementId).containsExactly("feed");

        session.click("leave", PRESS);
        assertThat(clicks).extracting(HubClick::elementId).containsExactly("feed", "leave");
    }

    @Test
    void aValueTheControlDoesNotOfferNeverReachesTheMod() {
        elements = List.of(
                Slider.of("size", TEXT, 1, 0, 10, 1),
                Dropdown.of("look", TEXT, "bat", Map.of("bat", TEXT)),
                Field.of("name", TEXT, "", 3),
                Toggle.of("cape", TEXT, true));

        for (String size : List.of("11", "-1", "NaN", "big")) {
            session.click("size", Optional.of(size));
        }
        session.click("look", Optional.of("wolf"));
        session.click("name", Optional.of("Vlad"));
        session.click("cape", Optional.of("maybe"));
        assertThat(session.click("cape", PRESS).notice()).isEqualTo("That value is not allowed.");
        assertNothingRan();

        session.click("size", Optional.of("10"));
        session.click("look", Optional.of("bat"));
        session.click("name", Optional.of("Vla"));
        session.click("cape", Optional.of("false"));
        assertThat(clicks)
                .extracting(click -> click.value().orElseThrow())
                .containsExactly("10", "bat", "Vla", "false");
    }

    @Test
    void aReplyOnlyOpensAPageThePlayerMaySee() {
        pages.register(
                "vampires",
                0,
                HubPage.of("vampires:secret", TEXT, who -> List.of()).onlyFor(who -> false));
        pages.register("vampires", 0, HubPage.of("vampires:shop", TEXT, who -> List.of()));

        reply = HubReply.none().opening("vampires:secret");
        assertThat(session.click("feed", PRESS).pageId()).isEqualTo(CLAN);

        reply = HubReply.none().opening("vampires:shop");
        assertThat(session.click("feed", PRESS).pageId()).isEqualTo("vampires:shop");
    }

    @Test
    void aCardOpensItsDetailsAndGoesBack() {
        elements = List.of(CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT)))
                .withDetails(Map.of("fangs", List.of(Buttons.of("row", HubButton.of("buy", TEXT))))));

        assertThat(session.click("buy", PRESS).notice()).isEqualTo(GONE);
        View details = session.click("fangs", PRESS);
        assertThat(details.elements()).extracting(HubElement::id).containsExactly("row");
        assertThat(details.canGoBack()).isTrue();
        assertNothingRan();

        session.click("buy", PRESS);
        assertThat(clicks).extracting(HubClick::elementId).containsExactly("buy");

        View back = session.back();
        assertThat(back.elements()).extracting(HubElement::id).containsExactly("grid");
        assertThat(back.canGoBack()).isFalse();
    }

    @Test
    void detailsOfACardThatIsGoneFallBackToThePage() {
        elements = List.of(CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT)))
                .withDetails(Map.of("fangs", List.of(Buttons.of("row", HubButton.of("buy", TEXT))))));
        session.click("fangs", PRESS);
        elements = List.of(CardGrid.of("grid", List.of()));

        View view = session.click("buy", PRESS);

        assertThat(view.notice()).isEqualTo(GONE);
        assertThat(view.elements()).extracting(HubElement::id).containsExactly("grid");
        assertThat(view.canGoBack()).isFalse();
        assertNothingRan();
    }

    private void assertNothingRan() {
        assertThat(clicks).isEmpty();
        assertThat(events).isEmpty();
    }
}
