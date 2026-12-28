package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.hub.HomePage;
import net.ofatech.controlcore.application.hub.HubPages;
import net.ofatech.controlcore.application.hub.HubSession;
import net.ofatech.controlcore.application.hub.ProfileFactsService;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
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
import net.ofatech.controlcore.domain.model.hub.HubView.View;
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
    private final Set<ControlPanelTab> builtIn = EnumSet.noneOf(ControlPanelTab.class);

    private PlayerInfo player;
    private HubPages pages;
    private HubSession session;
    private View view;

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
        session = new HubSession(
                player.id(),
                pages,
                (HomePage) ControlCoreApi.get().hub().home(),
                (ProfileFactsService) ControlCoreApi.get().hub().profile(),
                null,
                null,
                null,
                null,
                null,
                builtIn::contains,
                ControlCoreApi.get().settings(),
                TestTexts.english(),
                new EventPublisher() {
                    @Override
                    public <E extends DomainEvent> E publish(E event) {
                        events.add(event);
                        return event;
                    }
                });
        view = session.open(CLAN);
    }

    @Test
    void aClickRunsThePagesCodeOnceAndShowsItsNotice() {
        View view = click("feed", PRESS);

        assertThat(clicks).containsExactly(HubClick.of(player.id(), CLAN, "feed"));
        assertThat(view.notice()).isEqualTo("Fed");
        assertThat(view.pageId()).isEqualTo(CLAN);
        assertThat(events).containsExactly(new HubButtonPressed(player.id(), CLAN, "feed"));
    }

    @Test
    void aButtonThatIsGoneByNowDoesNothing() {
        elements = List.of();

        assertThat(click("feed", PRESS).notice()).isEqualTo(GONE);
        assertNothingRan();
    }

    @Test
    void aPlayerWhoLostTheRightGetsTheSameAnswerAndThePageCloses() {
        allowed = false;

        View view = click("feed", PRESS);

        assertThat(view.notice()).isEqualTo(GONE);
        assertThat(view.closed()).isTrue();
        assertThat(view.elements()).isEmpty();
        assertNothingRan();
    }

    @Test
    void aPageAnAdminHidMeanwhileTakesNoClicks() {
        pages.setEnabled(CLAN, false);

        assertThat(click("feed", PRESS).closed()).isTrue();
        assertNothingRan();
    }

    @Test
    void anUnavailableButtonGivesItsReason() {
        elements = List.of(Buttons.of("row", HubButton.of("feed", TEXT).unavailable(Text.of("Not hungry"))));

        assertThat(click("feed", PRESS).notice()).isEqualTo("Not hungry");
        assertNothingRan();
    }

    @Test
    void aDangerButtonNeedsTwoPressesInARow() {
        elements = List.of(
                Buttons.of("row", HubButton.of("leave", Text.of("Leave")).dangerous(), HubButton.of("feed", TEXT)));

        assertThat(click("leave", PRESS).notice()).isEqualTo("Press Leave again to confirm.");
        assertNothingRan();
        session.open(CLAN);
        click("leave", PRESS);
        assertNothingRan();
        click("feed", PRESS);
        click("leave", PRESS);
        assertThat(clicks).extracting(HubClick::elementId).containsExactly("feed");

        click("leave", PRESS);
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
            click("size", Optional.of(size));
        }
        click("look", Optional.of("wolf"));
        click("name", Optional.of("Vlad"));
        click("cape", Optional.of("maybe"));
        assertThat(click("cape", PRESS).notice()).isEqualTo("That value is not allowed.");
        assertNothingRan();

        click("size", Optional.of("10"));
        click("look", Optional.of("bat"));
        click("name", Optional.of("Vla"));
        click("cape", Optional.of("false"));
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
        assertThat(click("feed", PRESS).pageId()).isEqualTo(CLAN);

        reply = HubReply.none().opening("vampires:shop");
        assertThat(click("feed", PRESS).pageId()).isEqualTo("vampires:shop");
    }

    @Test
    void aCardOpensItsDetailsAndGoesBack() {
        elements = List.of(CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT)))
                .withDetails(Map.of("fangs", List.of(Buttons.of("row", HubButton.of("buy", TEXT))))));

        assertThat(click("buy", PRESS).notice()).isEqualTo(GONE);
        View details = click("fangs", PRESS);
        assertThat(details.elements()).extracting(HubElement::id).containsExactly("row");
        assertThat(details.canGoBack()).isTrue();
        assertNothingRan();

        click("buy", PRESS);
        assertThat(clicks).extracting(HubClick::elementId).containsExactly("buy");

        View back = session.back();
        assertThat(back.elements()).extracting(HubElement::id).containsExactly("grid");
        assertThat(back.canGoBack()).isFalse();
    }

    @Test
    void detailsOfACardThatIsGoneFallBackToThePage() {
        elements = List.of(CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT)))
                .withDetails(Map.of("fangs", List.of(Buttons.of("row", HubButton.of("buy", TEXT))))));
        click("fangs", PRESS);
        elements = List.of(CardGrid.of("grid", List.of()));

        View view = click("buy", PRESS);

        assertThat(view.notice()).isEqualTo(GONE);
        assertThat(view.elements()).extracting(HubElement::id).containsExactly("grid");
        assertThat(view.canGoBack()).isFalse();
        assertNothingRan();
    }

    @Test
    void theSecondClickOfADoubleClickDoesNotReachThePageTheFirstOneOpened() {
        List<String> bought = new ArrayList<>();
        pages.register(
                "vampires",
                0,
                HubPage.of("vampires:shop", TEXT, who -> elements).onClick(click -> {
                    bought.add(click.elementId());
                    return HubReply.none();
                }));
        reply = HubReply.of(Text.of("Welcome")).opening("vampires:shop");

        View shop = session.click(CLAN, "", "feed", PRESS).orElseThrow();
        assertThat(session.click(CLAN, "", "feed", PRESS)).isEmpty();

        assertThat(shop.pageId()).isEqualTo("vampires:shop");
        assertThat(shop.notice()).isEqualTo("Welcome");
        assertThat(clicks).hasSize(1);
        assertThat(bought).isEmpty();

        session.click("vampires:shop", "", "feed", PRESS);
        assertThat(bought).containsExactly("feed");
    }

    @Test
    void aClickDrawnOnAnotherCardOrOnThePageBehindItIsIgnored() {
        elements = List.of(CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT)))
                .withDetails(Map.of("fangs", List.of(Buttons.of("row", HubButton.of("buy", TEXT))))));

        assertThat(click("fangs", PRESS).cardId()).isEqualTo("fangs");
        assertThat(session.click(CLAN, "", "buy", PRESS)).isEmpty();
        assertThat(session.click(CLAN, "wings", "buy", PRESS)).isEmpty();
        session.back();
        assertThat(session.click(CLAN, "fangs", "buy", PRESS)).isEmpty();

        assertNothingRan();
    }

    @Test
    void aReplyOpensABuiltInPageOnlyIfThePlayerMaySeeIt() {
        reply = HubReply.of(Text.of("Look")).opening("controlcore:health");

        View refused = click("feed", PRESS);
        assertThat(refused.pageId()).isEqualTo(CLAN);
        assertThat(refused.builtIn()).isEmpty();

        builtIn.add(ControlPanelTab.HEALTH);
        View opened = click("feed", PRESS);
        assertThat(opened.builtIn()).contains(ControlPanelTab.HEALTH);
        assertThat(opened.closed()).isTrue();
        assertThat(opened.notice()).isEqualTo("Look");
    }

    private View click(String elementId, Optional<String> value) {
        view = session.click(view.pageId(), view.cardId(), elementId, value).orElseThrow();
        return view;
    }

    private void assertNothingRan() {
        assertThat(clicks).isEmpty();
        assertThat(events).isEmpty();
    }
}
