package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.model.ControlPanelRequest;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.Fact;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.ProfileFacts;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.hub.Tracked;
import net.ofatech.controlcore.domain.model.hub.Upcoming;
import net.ofatech.controlcore.domain.model.hub.WaitingItem;
import net.ofatech.controlcore.domain.model.hud.HudElement;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** CC-015: what each {@code actingFor} handle refuses, and that it refuses nothing the table allows. */
class ActingForRuntimeTest extends RuntimeTestBase {

    private static final List<String> ADMIN_NODES = List.of(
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
            "snapshots");
    private static final Text TEXT = Text.of("Text");
    private static final String CLAN = "vampires:clan";
    private static final String HUNT = "mymod:hunt";
    private static final String INVITE = "vampires:invite";

    private ControlCoreApi api;
    private PlayerInfo admin;
    private PlayerInfo guest;
    private PlayerInfo moderator;

    @BeforeEach
    void start() {
        platform.modCatalog.add("Someone:Vampires", false);
        runtime.setup();
        runtime.start();
        api = ControlCoreApi.get();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        moderator = platform.players.join("Moderator");
        platform.deniedNodesFor.put(guest.id(), FakePlatform.andActionNodes(ADMIN_NODES));
        List<String> all = new ArrayList<>(FakePlatform.andActionNodes(ADMIN_NODES));
        all.remove("players.kick");
        platform.deniedNodesFor.put(moderator.id(), all);
        for (PlayerInfo player : List.of(admin, guest, moderator)) {
            platform.connectedPublisher.publish(new PlayerJoined(player));
        }
        platform.messenger.sent.clear();
    }

    private static String code(Result<?> result) {
        assertThat(result.isFailure()).as("%s", result).isTrue();
        return result.error().code();
    }

    private static void ok(Result<?> result) {
        assertThat(result.isSuccess()).as("%s", result).isTrue();
    }

    private void assertMadeBy(PlayerInfo player) {
        ChangeRecord last = platform.changeLog.records.getLast();
        assertThat(last.actor().player()).contains(player.id());
        assertThat(last.source()).isEqualTo(ChangeRecord.Source.API);
    }

    @Test
    void thePanelOpensForOneselfAndForOthersOnlyForAdmins() {
        var asGuest = api.controlPanel().actingFor(guest.id());

        assertThat(code(asGuest.open(admin.id(), ControlPanelRequest.PLAYER_PREFERENCES)))
                .isEqualTo("ControlPanel.Forbidden");
        assertThat(code(asGuest.openForMod(admin.id(), "controlcore"))).isEqualTo("ControlPanel.Forbidden");
        assertThat(platform.controlPanel.opened).isEmpty();

        ok(asGuest.open(guest.id(), ControlPanelRequest.PLAYER_PREFERENCES));
        ok(api.controlPanel().actingFor(admin.id()).open(guest.id(), ControlPanelRequest.PLAYER_PREFERENCES));
        assertThat(platform.controlPanel.opened).hasSize(2);
    }

    @Test
    void theHudIsHiddenForOneselfAndForOthersOnlyByAdmins() {
        var asGuest = api.huds().actingFor(guest.id());

        asGuest.setHidden(admin.id(), true);
        assertThat(api.huds().isHidden(admin.id())).isFalse();
        asGuest.setHidden(guest.id(), true);
        assertThat(api.huds().isHidden(guest.id())).isTrue();
        api.huds().actingFor(admin.id()).setHidden(moderator.id(), true);
        assertThat(api.huds().isHidden(moderator.id())).isTrue();
        assertThat(platform.hiddenHud.get(moderator.id())).containsExactlyInAnyOrder(HudPart.values());
    }

    @Test
    void onlyAdminsRegisterHudElements() {
        int before = api.huds().elements().size();

        assertThat(code(api.huds().actingFor(guest.id()).register(HudElement.of("mymod", "map"))))
                .isEqualTo("Hud.Forbidden");
        assertThat(api.huds().elements()).hasSize(before);

        ok(api.huds().actingFor(admin.id()).register(HudElement.of("mymod", "map")));
        assertThat(api.huds().elements()).hasSize(before + 1);
    }

    @Test
    void onlyAdminsSendNotices() {
        var asGuest = api.notifications().actingFor(guest.id());

        asGuest.toast(admin.id(), "", "hello", ToastLevel.INFO, 5);
        asGuest.warning(admin.id(), "w", "careful", ToastLevel.WARNING, 0);
        asGuest.warningAll("w", "careful", ToastLevel.WARNING, 0);
        asGuest.toastAdmins("", "hello", ToastLevel.INFO, 5);
        asGuest.message(admin.id(), "hello");
        asGuest.broadcast("hello");
        asGuest.toAdmins("hello");
        asGuest.title(admin.id(), "a", "b");
        asGuest.titleAll("a", "b");
        asGuest.clearWarning(admin.id(), "w");

        assertThat(platform.overlay.shown.get(admin.id()).empty()).isTrue();
        assertThat(platform.messenger.sent).isEmpty();
        assertThat(platform.messenger.broadcasts).isEmpty();
        assertThat(platform.messenger.titles).isEmpty();

        api.notifications().actingFor(admin.id()).toast(guest.id(), "", "hello", ToastLevel.INFO, 5);
        assertThat(platform.overlay.shown.get(guest.id()).toasts()).hasSize(1);
        api.notifications().actingFor(admin.id()).message(guest.id(), "hi");
        assertThat(platform.messenger.sent).hasSize(1);
    }

    @Test
    void aSessionIsSeenByItsPlayerAndByWhoMaySeeThePlayersList() {
        var asGuest = api.sessions().actingFor(guest.id());

        assertThat(asGuest.find(guest.id())).isPresent();
        assertThat(asGuest.find(admin.id())).isEmpty();
        assertThat(asGuest.online()).isEmpty();
        assertThat(asGuest.world(admin.id())).isEmpty();
        assertThat(asGuest.inCombat(admin.id())).isFalse();

        var asModerator = api.sessions().actingFor(moderator.id());
        assertThat(asModerator.find(admin.id())).isPresent();
        assertThat(asModerator.online()).hasSize(3);
    }

    @Test
    void aThemeIsChosenByItsPlayerAndTheServerLookByAdmins() {
        var asGuest = api.themes().actingFor(guest.id());

        assertThat(code(asGuest.choose(admin.id(), "azure"))).isEqualTo("Themes.Forbidden");
        assertThat(api.themes().of(admin.id()).id()).isEqualTo("slate");
        assertThat(code(asGuest.setServerDefault("azure"))).isEqualTo("Themes.Forbidden");
        assertThat(api.themes().serverDefault().id()).isEqualTo("slate");
        Theme mine = Theme.of("crypt", TEXT, "@Ink = #ffffff;\n@Panel = #000000;\n", java.util.Map.of());
        assertThat(code(asGuest.register("vampires", mine))).isEqualTo("Themes.Forbidden");
        assertThat(api.themes().all()).extracting(Theme::id).doesNotContain("crypt");
        ok(api.themes().register("vampires", mine));
        asGuest.unregister("crypt");
        assertThat(api.themes().all()).extracting(Theme::id).contains("crypt");

        ok(asGuest.choose(guest.id(), "azure"));
        assertThat(api.themes().of(guest.id()).id()).isEqualTo("azure");
        var asAdmin = api.themes().actingFor(admin.id());
        ok(asAdmin.setServerDefault("grimoire"));
        assertThat(api.themes().serverDefault().id()).isEqualTo("grimoire");
        assertMadeBy(admin);
        asAdmin.unregister("crypt");
        assertThat(api.themes().all()).extracting(Theme::id).doesNotContain("crypt");
    }

    @Test
    void theHubOpensForOneselfAndForOthersOnlyForAdmins() {
        var asGuest = api.hub().actingFor(guest.id());

        assertThat(code(asGuest.open(admin.id(), "controlcore:mods"))).isEqualTo("Hub.Forbidden");
        assertThat(platform.controlPanel.opened).isEmpty();
        ok(asGuest.open(guest.id(), "controlcore:mods"));
        assertThat(platform.controlPanel.opened).hasSize(1);
        ok(api.hub().actingFor(admin.id()).open(guest.id(), "controlcore:mods"));
        assertThat(platform.controlPanel.opened).hasSize(2);
    }

    @Test
    void theOpenHubIsRefreshedAndClosedByItsPlayerAndByAdmins() {
        ok(api.hub().open(admin.id(), "controlcore:mods"));
        ok(api.hub().open(guest.id(), "controlcore:mods"));
        var asGuest = api.hub().actingFor(guest.id());

        assertThat(code(asGuest.refresh(admin.id()))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.close(admin.id()))).isEqualTo("Hub.Forbidden");
        assertThat(asGuest.openPage(admin.id())).isEmpty();
        assertThat(api.hub().openPage(admin.id())).contains("controlcore:mods");
        assertThat(platform.controlPanel.refreshed).isEmpty();

        assertThat(asGuest.openPage(guest.id())).contains("controlcore:mods");
        ok(asGuest.refresh(guest.id()));
        assertThat(api.hub().actingFor(admin.id()).openPage(guest.id())).contains("controlcore:mods");
        ok(api.hub().actingFor(admin.id()).close(guest.id()));
        assertThat(api.hub().openPage(guest.id())).isEmpty();
    }

    @Test
    void onlyAdminsChangeAndRegisterHubPages() {
        var asGuest = api.hub().actingFor(guest.id()).pages();
        var pages = api.hub().pages();
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> List.of()));

        assertThat(code(asGuest.setEnabled(CLAN, false))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.setPinned(CLAN, true))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.setOrder(CLAN, 99))).isEqualTo("Hub.Forbidden");
        assertThat(pages.isEnabled(CLAN)).isTrue();
        assertThat(pages.isPinned(CLAN)).isFalse();
        asGuest.register("wolves", 0, HubPage.of("wolves:den", TEXT, who -> List.of()));
        asGuest.unregister("vampires", CLAN);
        assertThat(pages.all()).extracting(HubPage::id).contains(CLAN).doesNotContain("wolves:den");

        var asAdmin = api.hub().actingFor(admin.id()).pages();
        ok(asAdmin.setEnabled(CLAN, false));
        assertThat(pages.isEnabled(CLAN)).isFalse();
        assertMadeBy(admin);
        ok(asAdmin.setPinned(CLAN, true));
        ok(asAdmin.setOrder(CLAN, 5));
        asAdmin.register("wolves", 0, HubPage.of("wolves:den", TEXT, who -> List.of()));
        assertThat(pages.all()).extracting(HubPage::id).contains("wolves:den");
        asAdmin.unregister("wolves", "wolves:den");
        assertThat(pages.all()).extracting(HubPage::id).doesNotContain("wolves:den");
    }

    @Test
    void aPlayerSeesTheirOwnPagesAndAdminsSeeEveryonesOwn() {
        api.hub().pages().register("vampires", 0, HubPage.of(CLAN, TEXT, who -> List.of()));
        var asGuest = api.hub().actingFor(guest.id()).pages();

        assertThat(asGuest.visibleTo(admin.id())).isEmpty();
        assertThat(code(asGuest.content(admin.id(), CLAN))).isEqualTo("Hub.Forbidden");
        assertThat(asGuest.visibleTo(guest.id())).isNotEmpty();
        ok(asGuest.content(guest.id(), CLAN));
        assertThat(api.hub().actingFor(admin.id()).pages().visibleTo(guest.id()))
                .isNotEmpty();
        ok(api.hub().actingFor(admin.id()).pages().content(guest.id(), CLAN));
    }

    @Test
    void onlyAdminsChangeHubExtensions() {
        var extensions = api.hub().extensions();
        extensions.register("wolves", 0, HubExtension.of("wolves:change", CLAN).hiding("title"));
        var asGuest = api.hub().actingFor(guest.id()).extensions();

        assertThat(code(asGuest.setEnabled("wolves:change", false))).isEqualTo("Hub.Forbidden");
        assertThat(extensions.isEnabled("wolves:change")).isTrue();
        asGuest.register("bears", 0, HubExtension.of("bears:change", CLAN).hiding("title"));
        asGuest.unregister("wolves", "wolves:change");
        assertThat(extensions.all()).extracting(HubExtension::id).containsExactly("wolves:change");

        var asAdmin = api.hub().actingFor(admin.id()).extensions();
        ok(asAdmin.setEnabled("wolves:change", false));
        assertThat(extensions.isEnabled("wolves:change")).isFalse();
        assertMadeBy(admin);
        asAdmin.register("bears", 0, HubExtension.of("bears:change", CLAN).hiding("title"));
        assertThat(extensions.all()).hasSize(2);
        asAdmin.unregister("bears", "bears:change");
        assertThat(extensions.all()).hasSize(1);
    }

    @Test
    void homeCardsAreSeenByTheirPlayerAndAdminsAndChangedByAdmins() {
        var home = api.hub().home();
        home.register("wolves", 0, card("wolves:moon"));
        var asGuest = api.hub().actingFor(guest.id()).home();

        assertThat(asGuest.visibleTo(admin.id())).isEmpty();
        assertThat(asGuest.visibleTo(guest.id())).extracting(HomeCard::id).containsExactly("wolves:moon");
        asGuest.register("bears", 0, card("bears:den"));
        asGuest.unregister("wolves", "wolves:moon");
        assertThat(home.visibleTo(guest.id())).extracting(HomeCard::id).containsExactly("wolves:moon");

        var asAdmin = api.hub().actingFor(admin.id()).home();
        assertThat(asAdmin.visibleTo(guest.id())).extracting(HomeCard::id).containsExactly("wolves:moon");
        asAdmin.register("bears", 0, card("bears:den"));
        assertThat(home.visibleTo(guest.id())).extracting(HomeCard::id).contains("bears:den");
        asAdmin.unregister("bears", "bears:den");
        assertThat(home.visibleTo(guest.id())).extracting(HomeCard::id).doesNotContain("bears:den");
    }

    @Test
    void profileContentIsForTheViewerThemselfAndFactsAreForAdmins() {
        var profile = api.hub().profile();
        PlayerId shown = guest.id();
        profile.register("wolves", 0, ProfileFacts.of("wolves:pack", (viewer, of) -> List.of(fact("pack"))));
        var asGuest = api.hub().actingFor(guest.id()).profile();
        var asAdmin = api.hub().actingFor(admin.id()).profile();

        assertThat(code(asAdmin.content(moderator.id(), shown))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.content(admin.id(), shown))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.content(guest.id(), shown))).isEqualTo("Hub.UnknownPage");
        assertThat(asAdmin.content(admin.id(), shown).value())
                .extracting(HubElement::id)
                .containsExactly("pack");

        asGuest.register("bears", 0, ProfileFacts.of("bears:den", (viewer, of) -> List.of(fact("den"))));
        asGuest.unregister("wolves", "wolves:pack");
        assertThat(profile.content(admin.id(), shown).value())
                .extracting(HubElement::id)
                .containsExactly("pack");

        asAdmin.register("bears", 0, ProfileFacts.of("bears:den", (viewer, of) -> List.of(fact("den"))));
        assertThat(profile.content(admin.id(), shown).value()).hasSize(2);
        asAdmin.unregister("bears", "bears:den");
        asAdmin.unregister("wolves", "wolves:pack");
        assertThat(profile.content(admin.id(), shown).value()).isEmpty();
    }

    @Test
    void favouritesAreTheActingPlayersOwnAndNobodyElses() {
        api.settings().register(SettingDefinition.player("homes", "compact", SettingType.bool(), false));
        var asGuest = api.hub().actingFor(guest.id()).favourites();
        var asAdmin = api.hub().actingFor(admin.id()).favourites();

        assertThat(code(asGuest.add(admin.id(), "homes:compact"))).isEqualTo("Hub.Forbidden");
        assertThat(code(asAdmin.add(guest.id(), "homes:compact"))).isEqualTo("Hub.Forbidden");
        assertThat(api.hub().favourites().of(guest.id())).isEmpty();
        assertThat(api.hub().favourites().of(admin.id())).isEmpty();

        ok(asGuest.add(guest.id(), "homes:compact"));
        assertThat(asGuest.of(guest.id())).containsExactly("homes:compact");
        assertThat(asAdmin.of(guest.id())).isEmpty();
        assertThat(code(asAdmin.remove(guest.id(), "homes:compact"))).isEqualTo("Hub.Forbidden");
        assertThat(code(asAdmin.move(guest.id(), "homes:compact", 0))).isEqualTo("Hub.Forbidden");
        assertThat(api.hub().favourites().of(guest.id())).containsExactly("homes:compact");
        ok(asGuest.move(guest.id(), "homes:compact", 0));
        ok(asGuest.remove(guest.id(), "homes:compact"));
        assertThat(api.hub().favourites().of(guest.id())).isEmpty();
    }

    @Test
    void aPlayerAnswersTheirOwnItemsAndAdminsPostThem() {
        var waiting = api.hub().waiting();
        var asGuest = api.hub().actingFor(guest.id()).waiting();
        var asAdmin = api.hub().actingFor(admin.id()).waiting();

        assertThat(code(asGuest.post(guest.id(), invite()))).isEqualTo("Hub.Forbidden");
        assertThat(waiting.of(guest.id())).isEmpty();
        ok(asAdmin.post(guest.id(), invite()));
        assertThat(waiting.of(guest.id())).hasSize(1);

        assertThat(code(asGuest.update(guest.id(), invite().withAnswer("maybe", TEXT))))
                .isEqualTo("Hub.Forbidden");
        assertThat(waiting.of(guest.id())).containsExactly(invite());
        asGuest.withdraw(guest.id(), INVITE);
        assertThat(waiting.of(guest.id())).hasSize(1);
        assertThat(asAdmin.of(guest.id())).isEmpty();
        assertThat(code(asAdmin.answer(guest.id(), INVITE, "yes"))).isEqualTo("Hub.Forbidden");
        assertThat(waiting.of(guest.id())).hasSize(1);

        assertThat(asGuest.of(guest.id())).hasSize(1);
        ok(asAdmin.update(guest.id(), invite().withAnswer("maybe", TEXT)));
        ok(asGuest.answer(guest.id(), INVITE, "yes"));
        assertThat(waiting.of(guest.id())).isEmpty();
        ok(asAdmin.post(guest.id(), invite()));
        asAdmin.withdraw(guest.id(), INVITE);
        assertThat(waiting.of(guest.id())).isEmpty();
    }

    @Test
    void aPlayerStopsTheirOwnTrackingAndAdminsStartIt() {
        var tracking = api.hub().tracking();
        var asGuest = api.hub().actingFor(guest.id()).tracking();
        var asAdmin = api.hub().actingFor(admin.id()).tracking();

        asGuest.track(guest.id(), hunt());
        assertThat(tracking.of(guest.id())).isEmpty();
        asAdmin.track(guest.id(), hunt());
        assertThat(tracking.of(guest.id())).contains(HUNT);

        asGuest.update(guest.id(), HUNT, hunt().withProgress(1, 2));
        asAdmin.end(guest.id(), HUNT);
        assertThat(asAdmin.of(guest.id())).isEmpty();
        assertThat(tracking.of(guest.id())).contains(HUNT);
        asGuest.end(admin.id(), HUNT);
        assertThat(asGuest.of(guest.id())).contains(HUNT);

        asAdmin.update(guest.id(), HUNT, hunt().withProgress(1, 2));
        asGuest.end(guest.id(), HUNT);
        assertThat(tracking.of(guest.id())).isEmpty();
    }

    @Test
    void aPlayerReadsTheirOwnComingUpAndAdminsPostAndWithdraw() {
        var upcoming = api.hub().upcoming();
        var asGuest = api.hub().actingFor(guest.id()).upcoming();
        var asAdmin = api.hub().actingFor(admin.id()).upcoming();
        Upcoming moon = Upcoming.of("mymod:moon", TEXT, platform.clock.now.plus(Duration.ofHours(1)));

        assertThat(code(asGuest.post(moon))).isEqualTo("Hub.Forbidden");
        assertThat(code(asGuest.post(guest.id(), moon))).isEqualTo("Hub.Forbidden");
        assertThat(upcoming.of(guest.id())).isEmpty();
        ok(asAdmin.post(moon));
        ok(asAdmin.post(guest.id(), Upcoming.of("mymod:own", TEXT, platform.clock.now.plus(Duration.ofHours(2)))));

        assertThat(asGuest.of(guest.id())).extracting(Upcoming::id).containsExactly("mymod:moon", "mymod:own");
        assertThat(asGuest.of(admin.id())).isEmpty();
        assertThat(asAdmin.of(guest.id())).isEmpty();

        asGuest.withdraw("mymod:moon");
        asGuest.withdraw(guest.id(), "mymod:own");
        assertThat(upcoming.of(guest.id())).hasSize(2);
        asAdmin.withdraw("mymod:moon");
        asAdmin.withdraw(guest.id(), "mymod:own");
        assertThat(upcoming.of(guest.id())).isEmpty();
    }

    private static HomeCard card(String id) {
        return HomeCard.of(id, who -> Card.of(id, TEXT, TEXT));
    }

    private static HubElement fact(String id) {
        return Fact.of(id, TEXT, TEXT);
    }

    private static Tracked hunt() {
        return Tracked.of(HUNT, Text.of("Hunt"), Text.of("Find the wolf"));
    }

    private static WaitingItem invite() {
        return WaitingItem.of(INVITE, "Someone:Vampires", TEXT, TEXT)
                .withAnswer("yes", Text.of("Join"))
                .withAnswer("no", Text.of("Refuse"));
    }
}
