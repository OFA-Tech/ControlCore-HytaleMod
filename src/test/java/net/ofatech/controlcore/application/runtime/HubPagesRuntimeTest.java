package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Heading;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubPagesRuntimeTest extends RuntimeTestBase {

    private static final String CLAN = "vampires:clan";
    private static final Text TEXT = Text.of("Clan");

    private HubPagesApi pages;
    private PlayerInfo player;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        pages = ControlCoreApi.get().hub().pages();
        player = platform.players.join("Guest");
        platform.deniedNodesFor.put(player.id(), List.of("admin", "settings", "players.reports"));
    }

    @Test
    void aModRegisteringAgainReplacesItsPage() {
        Subscription old = pages.register("vampires", 0, page(CLAN, "old"));
        pages.register("vampires", 0, page(CLAN, "new"));
        old.close();

        assertThat(pages.all()).hasSize(2);
        assertThat(pages.all()).extracting(p -> p.id()).containsExactlyInAnyOrder(CLAN, "controlcore:reports");
        assertThat(shown(CLAN)).containsExactly("new");
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    @Test
    void twoModsOnOnePageFollowTheClashRule() {
        pages.register("vampires", 0, page(CLAN, "vampires"));
        Subscription winner = pages.register("wolves", 5, page(CLAN, "wolves"));

        assertThat(shown(CLAN)).containsExactly("wolves");
        assertThat(ControlCoreApi.get().clashes().list()).singleElement().satisfies(clash -> {
            assertThat(clash.entryId()).isEqualTo(CLAN);
            assertThat(clash.winner().modId()).isEqualTo("wolves");
        });

        winner.close();
        assertThat(shown(CLAN)).containsExactly("vampires");

        pages.unregister("vampires", CLAN);
        assertThat(pages.all()).extracting(p -> p.id()).containsExactly("controlcore:reports");
    }

    @Test
    void whoMaySeeAPageIsAskedEveryTime() {
        AtomicBoolean allowed = new AtomicBoolean(true);
        pages.register("vampires", 0, page(CLAN, "in").onlyFor(who -> allowed.get()));
        assertThat(pages.visibleTo(player.id())).hasSize(1);
        assertThat(shown(CLAN)).containsExactly("in");

        allowed.set(false);

        assertThat(pages.visibleTo(player.id())).isEmpty();
        assertThat(errorOf(CLAN)).isEqualTo("Hub.UnknownPage");
        assertThat(errorOf("vampires:nothing")).isEqualTo("Hub.UnknownPage");
        assertThat(pages.all()).hasSize(2);
    }

    @Test
    void anIdUsedTwiceOnAPageIsRefusedEvenInsideAGrid() {
        pages.register(
                "vampires",
                0,
                HubPage.of(
                        CLAN,
                        TEXT,
                        who -> List.of(
                                Heading.of("lord", TEXT), CardGrid.of("grid", List.of(Card.of("lord", TEXT, TEXT))))));

        var content = pages.content(player.id(), CLAN);

        assertThat(content.error().code()).isEqualTo("Hub.DuplicateElement");
        assertThat(content.error().description()).contains("lord");
    }

    @Test
    void twoCardsMayNotOpenTheSameButtonId() {
        CardGrid grid = CardGrid.of("grid", List.of(Card.of("fangs", TEXT, TEXT), Card.of("wings", TEXT, TEXT)))
                .withDetails(Map.of(
                        "fangs", List.of(Buttons.of("fangs-row", HubButton.of("buy", TEXT))),
                        "wings", List.of(Buttons.of("wings-row", HubButton.of("buy", TEXT)))));
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> List.of(grid)));

        assertThat(errorOf(CLAN)).isEqualTo("Hub.DuplicateElement");
    }

    @Test
    void anAdminsSwitchTurnsAPageOffAndOnAgain() {
        pages.register("vampires", 0, page(CLAN, "in"));

        assertThat(pages.setEnabled(CLAN, false).isSuccess()).isTrue();
        assertThat(pages.visibleTo(player.id())).isEmpty();
        assertThat(errorOf(CLAN)).isEqualTo("Hub.UnknownPage");

        assertThat(platform.commands
                        .runAsConsole(
                                "cc-set", Map.of("id", "controlcore:hub-page.vampires.clan.enabled", "value", "true"))
                        .isSuccess())
                .isTrue();
        assertThat(shown(CLAN)).containsExactly("in");
        assertThat(pages.setEnabled("vampires:nothing", false).error().code()).isEqualTo("Hub.UnknownPage");
    }

    @Test
    void anAdminsOrderWinsOverTheModsOrder() {
        pages.register("vampires", 0, page("vampires:a", "a").withOrder(1));
        pages.register("vampires", 0, page("vampires:b", "b").withOrder(2));
        assertThat(ids()).containsExactly("vampires:a", "vampires:b");

        assertThat(pages.setOrder("vampires:b", 0).isSuccess()).isTrue();

        assertThat(ids()).containsExactly("vampires:b", "vampires:a");
    }

    @Test
    void aPinnedPageIsKnownAsPinned() {
        pages.register("vampires", 0, page(CLAN, "in"));
        assertThat(pages.isPinned(CLAN)).isFalse();

        assertThat(pages.setPinned(CLAN, true).isSuccess()).isTrue();

        assertThat(pages.isPinned(CLAN)).isTrue();
    }

    private static HubPage page(String id, String heading) {
        return HubPage.of(id, TEXT, player -> List.of(Heading.of(heading, TEXT)));
    }

    private List<String> shown(String id) {
        return pages.content(player.id(), id).value().stream()
                .map(HubElement::id)
                .toList();
    }

    private List<String> ids() {
        return pages.visibleTo(player.id()).stream().map(HubPage::id).toList();
    }

    private String errorOf(String id) {
        return pages.content(player.id(), id).error().code();
    }
}
