package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubProfileApi;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Empty;
import net.ofatech.controlcore.domain.model.hub.HubElement.Fact;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.ProfileFacts;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubProfileRuntimeTest extends RuntimeTestBase {

    private static final Text TEXT = Text.of("Blood");

    private final List<HubClick> clicks = new ArrayList<>();
    private final List<PlayerId> clickedOn = new ArrayList<>();
    private PlayerInfo admin;
    private PlayerInfo banManager;
    private PlayerId shown;
    private HubProfileApi profile;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        banManager = platform.players.join("BanManager");
        shown = platform.players.join("Shown").id();
        platform.deniedNodesFor.put(banManager.id(), List.of("admin", "settings", "players"));
        profile = ControlCoreApi.get().hub().profile();
    }

    @Test
    void theContentGetsTheViewerFirstAndThenThePlayerShown() {
        List<PlayerId> asked = new ArrayList<>();
        profile.register("vampires", 0, ProfileFacts.of("vampires:blood", (viewer, of) -> {
            asked.add(viewer);
            asked.add(of);
            return List.of(fact("blood"));
        }));

        assertThat(ids(profile.content(admin.id(), shown).value())).containsExactly("blood");
        assertThat(asked).containsExactly(admin.id(), shown);
    }

    @Test
    void theFactsOfAllModsAreOnOnePageInOrder() {
        profile.register("wolves", 0, facts("wolves:pack", "pack").withOrder(5));
        profile.register("vampires", 0, facts("vampires:blood", "blood").withOrder(1));
        HubView hub = hubOf(admin);

        assertThat(hub.hasExtras(page(shown))).isTrue();
        assertThat(ids(hub.open(page(shown)).elements())).containsExactly("blood", "pack");
    }

    @Test
    void withoutFactsThereIsNoPage() {
        profile.register("vampires", 0, ProfileFacts.of("vampires:blood", (viewer, of) -> List.of()));
        HubView hub = hubOf(admin);

        assertThat(hub.hasExtras(page(shown))).isFalse();
        assertThat(hub.open(page(shown)).closed()).isTrue();
        assertThat(profile.content(admin.id(), shown).value()).isEmpty();
    }

    @Test
    void aClickTellsTheModWhoseProfileItWasAndBackLeadsToPlayers() {
        profile.register("vampires", 0, clickable("vampires:blood", "drain"));
        HubView hub = hubOf(admin);
        hub.open(page(shown));

        hub.click(page(shown), "", "drain", Optional.empty());

        assertThat(clicks).containsExactly(HubClick.of(admin.id(), page(shown), "drain"));
        assertThat(clickedOn).containsExactly(shown);
        assertThat(hub.current().canGoBack()).isTrue();
        assertThat(hub.back().builtIn()).contains(ControlPanelTab.PLAYERS);
    }

    @Test
    void aLateClickNeverReachesAnotherPlayersProfile() {
        profile.register("vampires", 0, clickable("vampires:blood", "drain"));
        HubView hub = hubOf(admin);
        hub.open(page(shown));
        hub.open(page(banManager.id()));

        assertThat(hub.click(page(shown), "", "drain", Optional.empty())).isEmpty();
        assertThat(clicks).isEmpty();
    }

    /** Bans alone open the Players page, but not the details of a player. */
    @Test
    void whoMayNotSeeDetailsGetsNothing() {
        profile.register("vampires", 0, clickable("vampires:blood", "drain"));
        HubView hub = hubOf(banManager);

        assertThat(platform.controlPanel.lastContent.players()).isPresent();
        assertThat(hub.hasExtras(page(shown))).isFalse();
        assertThat(hub.open(page(shown)).closed()).isTrue();
        assertThat(profile.content(banManager.id(), shown).error().code()).isEqualTo("Hub.UnknownPage");
        assertThat(platform.commands
                        .run("cc-hub", banManager, Map.of("page", page(shown)))
                        .error()
                        .code())
                .isEqualTo("Hub.UnknownPage");
    }

    @Test
    void theRightIsCheckedAgainOnEveryClick() {
        profile.register("vampires", 0, clickable("vampires:blood", "drain"));
        HubView hub = hubOf(admin);
        hub.open(page(shown));

        platform.deniedNodesFor.put(admin.id(), List.of("admin", "settings", "players"));
        hub.click(page(shown), "", "drain", Optional.empty());

        assertThat(clicks).isEmpty();
    }

    @Test
    void theCommandOpensAProfileWhateverTheCase() {
        profile.register("vampires", 0, facts("vampires:blood", "blood"));

        assertThat(platform.commands
                        .run("cc-hub", admin, Map.of("page", page(shown).toUpperCase(java.util.Locale.ROOT)))
                        .isSuccess())
                .isTrue();
        assertThat(platform.controlPanel.lastContent.hub().pageId()).isEqualTo(page(shown));
        assertThat(hubOf(admin).open("controlcore:profile/nobody").closed()).isTrue();
    }

    @Test
    void factsThatFailOrRepeatAnIdOnlyGetTheirOwnError() {
        profile.register("bears", 0, facts("bears:den", "den"));
        for (BiFunction<PlayerId, PlayerId, List<HubElement>> broken :
                List.<BiFunction<PlayerId, PlayerId, List<HubElement>>>of(
                        (viewer, of) -> {
                            throw new IllegalStateException("boom");
                        },
                        (viewer, of) -> {
                            throw new NoSuchMethodError("boom");
                        },
                        (viewer, of) -> null,
                        (viewer, of) -> List.of(fact("den")))) {
            profile.register("wolves", 0, ProfileFacts.of("wolves:pack", broken));

            List<HubElement> content = profile.content(admin.id(), shown).value();

            assertThat(content).hasSize(2);
            assertThat(content.getFirst().id()).isEqualTo("den");
            assertThat(content.getLast()).isInstanceOf(Empty.class);
        }
    }

    @Test
    void aFailingClickIsAnsweredWithANotice() {
        profile.register("vampires", 0, clickable("vampires:blood", "drain").onClick((click, of) -> {
            throw new IllegalStateException("boom");
        }));
        HubView hub = hubOf(admin);
        hub.open(page(shown));

        assertThat(hub.click(page(shown), "", "drain", Optional.empty())
                        .orElseThrow()
                        .notice())
                .contains("Vampires");
    }

    @Test
    void twoModsWithOneIdAreAClashAndClosingTakesTheFactsOut() {
        Subscription first = profile.register("bears", 0, facts("shared:id", "b"));
        profile.register("wolves", 0, facts("shared:id", "w"));

        assertThat(ids(profile.content(admin.id(), shown).value())).containsExactly("b");
        assertThat(ControlCoreApi.get().clashes().list()).hasSize(1);

        first.close();
        assertThat(ids(profile.content(admin.id(), shown).value())).containsExactly("w");
        profile.unregister("Wolves", "SHARED:ID");
        assertThat(profile.content(admin.id(), shown).value()).isEmpty();
    }

    @Test
    void aPlayerWhoWasNeverHereStillHasAPage() {
        PlayerId unknown = PlayerId.of(UUID.randomUUID());
        profile.register("vampires", 0, facts("vampires:blood", "blood"));

        assertThat(hubOf(admin).open(page(unknown)).closed()).isFalse();
    }

    private ProfileFacts clickable(String id, String button) {
        return ProfileFacts.of(id, (viewer, of) -> List.of(Buttons.of(button + "-row", HubButton.of(button, TEXT))))
                .onClick((click, of) -> {
                    clicks.add(click);
                    clickedOn.add(of);
                    return HubReply.none();
                });
    }

    private static ProfileFacts facts(String id, String element) {
        return ProfileFacts.of(id, (viewer, of) -> List.of(fact(element)));
    }

    private static HubElement fact(String id) {
        return Fact.of(id, TEXT, TEXT);
    }

    private static String page(PlayerId player) {
        return "controlcore:profile/" + player;
    }

    private static List<String> ids(List<HubElement> elements) {
        return elements.stream().map(HubElement::id).toList();
    }

    private HubView hubOf(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }
}
