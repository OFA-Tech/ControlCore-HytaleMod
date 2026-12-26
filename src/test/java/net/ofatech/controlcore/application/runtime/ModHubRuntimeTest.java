package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.domain.event.HubPageOpened;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubElement.Slider;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.MenuEntry;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ModHubRuntimeTest extends RuntimeTestBase {

    private static final String MOD_HUB = "controlcore:mod-hub";
    private static final String CLAN = "vampires:clan";
    private static final Text TEXT = Text.of("Clan");

    private final List<HubClick> clicks = new ArrayList<>();
    private PlayerInfo admin;
    private PlayerInfo guest;
    private HubPagesApi pages;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        guest = platform.players.join("Guest");
        platform.deniedNodesFor.put(
                guest.id(),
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
                        "players.reports"));
        pages = ControlCoreApi.get().hub().pages();
    }

    @Test
    void withoutPagesTheModHubSaysSo() {
        assertThat(hubOf(guest).open(MOD_HUB).elements())
                .singleElement()
                .isInstanceOfSatisfying(
                        HubElement.Empty.class,
                        empty -> assertThat(empty.text().fallbackText()).isEqualTo("No mod has added a page yet."));
    }

    @Test
    void theModHubHasACardPerPageThatThePlayerMaySeeGroupedByMod() {
        addClan();
        pages.register("vampires", 0, HubPage.of("vampires:shop", TEXT, who -> List.of()));
        pages.register("wolves", 0, HubPage.of("wolves:pack", TEXT, who -> List.of()));
        pages.register(
                "wolves", 0, HubPage.of("wolves:secret", TEXT, who -> List.of()).onlyFor(who -> false));
        HubView hub = hubOf(guest);

        HubView.View overview = hub.open(MOD_HUB);

        assertThat(overview.elements())
                .filteredOn(CardGrid.class::isInstance)
                .extracting(
                        grid -> ((CardGrid) grid).cards().stream().map(Card::id).toList())
                .containsExactly(List.of(CLAN, "vampires:shop"), List.of("wolves:pack"));
        assertThat(overview.canGoBack()).isFalse();
        assertThat(hub.click(MOD_HUB, "", CLAN, Optional.empty()).orElseThrow().pageId())
                .isEqualTo(CLAN);
        assertThat(hub.back().pageId()).isEqualTo(MOD_HUB);
    }

    @Test
    void onlyAdminsGetThePinButtonAndAForgedPinDoesNothing() {
        addClan();
        HubView guests = hubOf(guest);
        assertThat(pinButton(guests.open(MOD_HUB))).isEmpty();
        guests.click(MOD_HUB, "", "pin:" + CLAN, Optional.empty());
        assertThat(pages.isPinned(CLAN)).isFalse();

        HubView admins = hubOf(admin);
        assertThat(pinButton(admins.open(MOD_HUB))).isPresent();
        admins.click(MOD_HUB, "", "pin:" + CLAN, Optional.empty());
        assertThat(pages.isPinned(CLAN)).isTrue();
        assertThat(guests.pinned()).extracting(MenuEntry::id).containsExactly(CLAN);

        admins.click(MOD_HUB, "", "pin:" + CLAN, Optional.empty());
        assertThat(guests.pinned()).isEmpty();
    }

    @Test
    void aModsPageOpensByItsIdAndCountsAsThePageThatIsOpen() {
        addClan();
        List<HubPageOpened> opened = new ArrayList<>();
        ControlCoreApi.get().events().subscribe(HubPageOpened.class, opened::add);

        assertThat(platform.commands.run("cc-hub", guest, Map.of("page", CLAN)).isSuccess())
                .isTrue();

        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.MOD_HUB);
        assertThat(platform.controlPanel.lastContent.hub().current().pageId()).isEqualTo(CLAN);
        assertThat(platform.controlPanel.lastContent.hub().current().title()).isEqualTo(TEXT);
        assertThat(ControlCoreApi.get().hub().openPage(guest.id())).contains(CLAN);
        assertThat(opened).containsExactly(new HubPageOpened(guest.id(), CLAN));

        pages.setEnabled(CLAN, false);
        assertThat(platform.commands
                        .run("cc-hub", guest, Map.of("page", CLAN))
                        .error()
                        .code())
                .isEqualTo("Hub.UnknownPage");
    }

    @Test
    void lastPageUsedAlsoRemembersAModsPage() {
        addClan();
        platform.commands.run("cc-pref", admin, Map.of("id", "controlcore:panel-start-tab", "value", "Last page used"));
        platform.commands.run("cc-hub", admin, Map.of("page", CLAN));
        platform.controlPanel.dismiss(admin.id());

        platform.commands.run("cc-hub", admin, Map.of());

        assertThat(platform.controlPanel.lastContent.hub().current().pageId()).isEqualTo(CLAN);
    }

    @Test
    void aSliderValueIsPutOnItsStepBecauseTheGameSendsFloats() {
        pages.register(
                "vampires",
                0,
                HubPage.of(CLAN, TEXT, who -> List.of(Slider.of("size", TEXT, 0, 0, 0.1, 0.05)))
                        .onClick(click -> {
                            clicks.add(click);
                            return HubReply.none();
                        }));
        HubView hub = hubOf(guest);
        hub.open(CLAN);

        hub.click(CLAN, "", "size", Optional.of(Double.toString(0.1f)));
        hub.click(CLAN, "", "size", Optional.of("0.04"));

        assertThat(clicks).extracting(click -> click.value().orElseThrow()).containsExactly("0.1", "0.05");
    }

    private void addClan() {
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> List.of()));
    }

    private HubView hubOf(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private static Optional<HubButton> pinButton(HubView.View overview) {
        return overview.elements().stream()
                .filter(CardGrid.class::isInstance)
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .flatMap(card -> card.button().stream())
                .findFirst();
    }
}
