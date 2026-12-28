package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.hub.HomePage;
import net.ofatech.controlcore.application.hub.HubPages;
import net.ofatech.controlcore.application.hub.HubSession;
import net.ofatech.controlcore.application.hub.ProfileFactsService;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Empty;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView.View;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.fakes.TestTexts;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubFailureRuntimeTest extends RuntimeTestBase {

    private static final String CLAN = "vampires:clan";
    private static final Text TEXT = Text.of("Feed");
    private static final List<HubElement> BUTTON = List.of(Buttons.of("row", HubButton.of("feed", TEXT)));

    private PlayerInfo player;
    private HubPages pages;
    private HubSession session;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        pages = (HubPages) ControlCoreApi.get().hub().pages();
        player = platform.players.join("Guest");
        platform.deniedNodesFor.put(player.id(), List.of("admin", "settings", "players.reports"));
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
                tab -> false,
                ControlCoreApi.get().settings(),
                TestTexts.english(),
                new EventPublisher() {
                    @Override
                    public <E extends DomainEvent> E publish(E event) {
                        return event;
                    }
                });
        pages.register("wolves", 0, HubPage.of("wolves:pack", TEXT, who -> BUTTON));
    }

    @Test
    void contentThatThrowsShowsOneErrorWithTheModsNameAndOtherPagesStillWork() {
        for (Function<PlayerId, List<HubElement>> broken : List.<Function<PlayerId, List<HubElement>>>of(
                who -> {
                    throw new IllegalStateException("boom");
                },
                who -> {
                    throw new NoSuchMethodError("boom");
                },
                who -> null)) {
            pages.register("vampires", 0, HubPage.of(CLAN, TEXT, broken));

            View view = session.open(CLAN);

            assertThat(view.pageId()).isEqualTo(CLAN);
            assertThat(view.elements())
                    .singleElement()
                    .isInstanceOfSatisfying(
                            Empty.class,
                            error -> assertThat(error.text().fallbackText()).contains("Vampires"));
            assertThat(pages.content(player.id(), CLAN).error().code()).isEqualTo("Hub.PageFailed");
            assertThat(pages.visibleTo(player.id())).hasSize(2);
            assertThat(session.open("wolves:pack").elements()).isEqualTo(BUTTON);
        }
    }

    @Test
    void aFailingClickTellsThePlayerAndLeavesThePageOpen() {
        for (Function<HubClick, HubReply> broken : List.<Function<HubClick, HubReply>>of(
                click -> {
                    throw new IllegalStateException("boom");
                },
                click -> {
                    throw new NoClassDefFoundError("boom");
                },
                click -> null)) {
            pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> BUTTON).onClick(broken));
            session.open(CLAN);

            View view = session.click(CLAN, "", "feed", Optional.empty()).orElseThrow();

            assertThat(view.notice()).contains("Vampires");
            assertThat(view.elements()).isEqualTo(BUTTON);
        }
    }

    @Test
    void aPageThatCannotSayWhoMaySeeItIsHidden() {
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> BUTTON).onlyFor(who -> {
            throw new NoClassDefFoundError("boom");
        }));

        assertThat(pages.visibleTo(player.id())).extracting(HubPage::id).containsExactly("wolves:pack");
        assertThat(pages.content(player.id(), CLAN).error().code()).isEqualTo("Hub.UnknownPage");
        assertThat(errorsLogged()).isEqualTo(1);
    }

    @Test
    void anErrorIsLoggedOnceUntilThePageWorksAgain() {
        boolean[] broken = {true};
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> {
            if (broken[0]) {
                throw new IllegalStateException("boom");
            }
            return BUTTON;
        }));

        session.open(CLAN);
        session.open(CLAN);
        assertThat(errorsLogged()).isEqualTo(1);

        broken[0] = false;
        session.open(CLAN);
        broken[0] = true;
        session.open(CLAN);
        assertThat(errorsLogged()).isEqualTo(2);
    }

    private long errorsLogged() {
        return platform.log.lines.stream()
                .filter(line -> line.startsWith("ERROR") && line.contains(CLAN))
                .count();
    }
}
