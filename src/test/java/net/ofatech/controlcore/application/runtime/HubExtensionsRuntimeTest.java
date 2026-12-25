package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HubExtensionsApi;
import net.ofatech.controlcore.api.HubPagesApi;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubClick;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubElement.Empty;
import net.ofatech.controlcore.domain.model.hub.HubElement.Heading;
import net.ofatech.controlcore.domain.model.hub.HubExtension;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.text.Text;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HubExtensionsRuntimeTest extends RuntimeTestBase {

    private static final String CLAN = "vampires:clan";
    private static final String MODS = "controlcore:mods";
    private static final String HEALTH = "controlcore:health";
    private static final Text TEXT = Text.of("Clan");

    private final List<HubClick> pageClicks = new ArrayList<>();
    private final List<HubClick> extensionClicks = new ArrayList<>();
    private PlayerInfo admin;
    private PlayerInfo guest;
    private HubPagesApi pages;
    private HubExtensionsApi extensions;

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
                        "snapshots"));
        pages = ControlCoreApi.get().hub().pages();
        extensions = ControlCoreApi.get().hub().extensions();
        pages.register(
                "vampires",
                0,
                HubPage.of(CLAN, TEXT, who -> List.of(heading("title"), Buttons.of("row", HubButton.of("feed", TEXT))))
                        .onClick(click -> {
                            pageClicks.add(click);
                            return HubReply.none();
                        }));
    }

    @Test
    void whatModsAddComesAfterThePagesOwnByPriorityThenModId() {
        extensions.register("wolves", 0, adding("wolves:late", CLAN, "w"));
        extensions.register("bears", 0, adding("bears:early", CLAN, "b"));
        extensions.register("zebras", 5, adding("zebras:first", CLAN, "z"));

        assertThat(shown(CLAN)).containsExactly("title", "row", "z", "b", "w");
        assertThat(extensions.of(CLAN))
                .extracting(HubExtension::id)
                .containsExactly("zebras:first", "bears:early", "wolves:late");
        assertThat(extensions.all()).hasSize(3);
    }

    @Test
    void theSettingRowsOfAPageAndAnAdditionNameTheModThatAddedThem() {
        extensions.register("wolves", 0, adding("wolves:late", CLAN, "w"));
        platform.commands.run(COMMAND, admin, java.util.Map.of());

        var rows = platform
                .controlPanel
                .lastContent
                .settings()
                .snapshot(net.ofatech.controlcore.domain.model.settings.SettingScope.SERVER, java.util.Optional.empty())
                .stream()
                .filter(row -> row.id().toString().startsWith("controlcore:hub-page.vampires.clan.")
                        || row.id().toString().startsWith("controlcore:hub-extension.wolves"))
                .toList();

        assertThat(rows).hasSize(4);
        assertThat(rows).extracting(row -> row.definition().modName()).containsOnly("Vampires", "Wolves");
    }

    @Test
    void anExtensionCanWaitForItsPageAndIsGoneWhenClosed() {
        Subscription added = extensions.register("wolves", 0, adding("wolves:more", "bears:cave", "w"));
        pages.register("bears", 0, HubPage.of("bears:cave", TEXT, who -> List.of()));
        assertThat(shown("bears:cave")).containsExactly("w");

        added.close();
        assertThat(shown("bears:cave")).isEmpty();

        extensions.register("wolves", 0, adding("wolves:more", "bears:cave", "w"));
        extensions.unregister("wolves", "wolves:more");
        assertThat(extensions.all()).isEmpty();
    }

    @Test
    void elementsOfAModsPageCanBeHiddenAndReplaced() {
        extensions.register(
                "wolves",
                0,
                HubExtension.of("wolves:change", CLAN).hiding("title").replacing("row", heading("instead")));

        assertThat(shown(CLAN)).containsExactly("instead");
    }

    @Test
    void anElementThePageDoesNotHaveIsNotAddedByReplacingIt() {
        extensions.register(
                "wolves", 0, HubExtension.of("wolves:change", CLAN).replacing("secret", heading("instead")));

        assertThat(shown(CLAN)).containsExactly("title", "row");
    }

    @Test
    void controlCoresOwnPagesCannotBeHiddenOrReplacedInPart() {
        for (HubExtension change : List.of(
                HubExtension.of("wolves:change", HEALTH).hiding("title"),
                HubExtension.of("wolves:change", HEALTH).replacing("title", heading("x")))) {
            assertThatThrownBy(() -> extensions.register("wolves", 0, change))
                    .isInstanceOf(DomainException.class)
                    .hasMessageContaining("Hub.FixedPage");
        }
        assertThat(extensions.all()).isEmpty();
    }

    @Test
    void anExtensionOfABuiltInPageOpensAsAListAndGoesBackToThePage() {
        extensions.register("wolves", 0, clickable("wolves:more", MODS, "howl"));
        HubView hub = hubOf(guest);

        assertThat(hub.hasExtras(MODS)).isTrue();
        assertThat(hub.hasExtras(HEALTH)).isFalse();
        HubView.View extras = hub.open(MODS);

        assertThat(extras.elements()).extracting(HubElement::id).containsExactly("howl-row");
        hub.click(MODS, "", "howl", Optional.empty());
        assertThat(extensionClicks).containsExactly(HubClick.of(guest.id(), MODS, "howl"));
        assertThat(hub.back().builtIn()).contains(ControlPanelTab.MODS);
    }

    @Test
    void aBuiltInPageWithoutActiveExtensionsIsNotCheckedForRights() {
        extensions.register("wolves", 0, adding("wolves:more", HEALTH, "w"));
        extensions.setEnabled("wolves:more", false);
        HubView hub = hubOf(admin);
        int reads = platform.serverConfig.reads.get();

        assertThat(hub.hasExtras(MODS)).isFalse();
        assertThat(hub.hasExtras(HEALTH)).isFalse();

        assertThat(platform.serverConfig.reads.get()).isEqualTo(reads);
    }

    @Test
    void anExtensionNeverShowsOnAPageThePlayerMayNotSee() {
        extensions.register("wolves", 0, adding("wolves:more", HEALTH, "w"));
        extensions.register("wolves", 0, adding("wolves:clan", CLAN, "w"));
        pages.register("vampires", 0, HubPage.of(CLAN, TEXT, who -> List.of()).onlyFor(admin.id()::equals));

        HubView guests = hubOf(guest);
        assertThat(guests.hasExtras(HEALTH)).isFalse();
        assertThat(guests.open(HEALTH).closed()).isTrue();
        assertThat(guests.open(CLAN).closed()).isTrue();
        assertThat(pages.content(guest.id(), CLAN).error().code()).isEqualTo("Hub.UnknownPage");

        assertThat(hubOf(admin).open(HEALTH).elements())
                .extracting(HubElement::id)
                .containsExactly("w");
    }

    @Test
    void aClickReachesTheModThatPutTheButtonThere() {
        extensions.register("wolves", 0, clickable("wolves:more", CLAN, "howl"));
        HubView hub = hubOf(guest);
        hub.open(CLAN);

        hub.click(CLAN, "", "howl", Optional.empty());
        assertThat(extensionClicks).containsExactly(HubClick.of(guest.id(), CLAN, "howl"));
        assertThat(pageClicks).isEmpty();

        hub.click(CLAN, "", "feed", Optional.empty());
        assertThat(pageClicks).hasSize(1);
        assertThat(extensionClicks).hasSize(1);
    }

    @Test
    void aReplacedElementsClicksGoToTheModThatReplacedIt() {
        extensions.register(
                "wolves",
                0,
                HubExtension.of("wolves:change", CLAN)
                        .replacing("row", Buttons.of("row", HubButton.of("feed", TEXT)))
                        .onClick(this::remember));
        HubView hub = hubOf(guest);
        hub.open(CLAN);

        hub.click(CLAN, "", "feed", Optional.empty());

        assertThat(pageClicks).isEmpty();
        assertThat(extensionClicks).hasSize(1);
    }

    @Test
    void twoModsReplacingOneElementAreAClashAndTheRuleDecides() {
        extensions.register("wolves", 0, HubExtension.of("wolves:a", CLAN).replacing("title", heading("w")));
        extensions.register("bears", 0, HubExtension.of("bears:a", CLAN).replacing("title", heading("b")));

        assertThat(shown(CLAN)).containsExactly("b", "row");
        assertThat(ControlCoreApi.get().clashes().list()).singleElement().satisfies(clash -> {
            assertThat(clash.entryId()).isEqualTo("vampires:clan/title");
            assertThat(clash.winner().modId()).isEqualTo("bears");
        });

        extensions.setEnabled("bears:a", false);
        assertThat(shown(CLAN)).containsExactly("w", "row");

        extensions.unregister("bears", "bears:a");
        assertThat(ControlCoreApi.get().clashes().list()).isEmpty();
    }

    @Test
    void aFailingExtensionShowsOnlyItsOwnError() {
        extensions.register("bears", 0, adding("bears:fine", CLAN, "b"));
        for (Function<PlayerId, List<HubElement>> broken : List.<Function<PlayerId, List<HubElement>>>of(
                who -> {
                    throw new IllegalStateException("boom");
                },
                who -> {
                    throw new NoSuchMethodError("boom");
                },
                who -> null,
                who -> List.of(heading("title")))) {
            extensions.register(
                    "wolves", 0, HubExtension.of("wolves:more", CLAN).adding(broken));

            List<HubElement> content = pages.content(guest.id(), CLAN).value();

            assertThat(content).hasSize(4);
            assertThat(content.subList(0, 3)).extracting(HubElement::id).containsExactly("title", "row", "b");
            assertThat(content.getLast())
                    .isInstanceOfSatisfying(
                            Empty.class,
                            error -> assertThat(error.text().fallbackText()).contains("Wolves"));
        }
    }

    @Test
    void aReplacementThatRepeatsAnIdLeavesTheElementAndShowsTheError() {
        extensions.register(
                "wolves",
                0,
                HubExtension.of("wolves:change", CLAN).replacing("title", Buttons.of("x", HubButton.of("feed", TEXT))));

        List<HubElement> content = pages.content(guest.id(), CLAN).value();

        assertThat(content.subList(0, 2)).extracting(HubElement::id).containsExactly("title", "row");
        assertThat(content.getLast()).isInstanceOf(Empty.class);
    }

    @Test
    void anAdminCanTurnAnExtensionOff() {
        extensions.register("wolves", 0, clickable("wolves:more", CLAN, "howl"));
        HubView hub = hubOf(guest);
        hub.open(CLAN);

        assertThat(platform.commands
                        .runAsConsole(
                                "cc-set",
                                Map.of("id", "controlcore:hub-extension.wolves.more.enabled", "value", "false"))
                        .isSuccess())
                .isTrue();

        assertThat(extensions.isEnabled("wolves:more")).isFalse();
        assertThat(shown(CLAN)).containsExactly("title", "row");
        hub.click(CLAN, "", "howl", Optional.empty());
        assertThat(extensionClicks).isEmpty();

        assertThat(extensions.setEnabled("wolves:more", true).isSuccess()).isTrue();
        assertThat(shown(CLAN)).containsExactly("title", "row", "howl-row");
        assertThat(extensions.setEnabled("wolves:nothing", true).error().code()).isEqualTo("Hub.UnknownExtension");
    }

    @Test
    void theCommandsListAndChangePagesForAdminsOnly() {
        extensions.register("wolves", 0, adding("wolves:more", CLAN, "w"));

        String list = platform.commands
                .runAsConsole("cc-hub-pages", Map.of())
                .value()
                .text()
                .orElseThrow();
        assertThat(list).contains(CLAN, "wolves:more");
        assertThat(platform.commands
                        .run("cc-hub-pages", guest, Map.of())
                        .error()
                        .code())
                .isEqualTo("Hub.Forbidden");

        Map<String, Object> change = Map.of("page", CLAN, "enabled", false, "pinned", true, "order", 7);
        assertThat(platform.commands.run("cc-hub-page", guest, change).isFailure())
                .isTrue();
        assertThat(pages.isEnabled(CLAN)).isTrue();

        assertThat(platform.commands.run("cc-hub-page", admin, change).isSuccess())
                .isTrue();
        assertThat(pages.isEnabled(CLAN)).isFalse();
        assertThat(pages.isPinned(CLAN)).isTrue();

        assertThat(platform.commands
                        .run("cc-hub-page", admin, Map.of("page", "wolves:nothing", "enabled", true))
                        .error()
                        .code())
                .isEqualTo("Hub.UnknownPage");
    }

    private HubReply remember(HubClick click) {
        extensionClicks.add(click);
        return HubReply.none();
    }

    private HubExtension clickable(String id, String page, String button) {
        return HubExtension.of(id, page)
                .adding(who -> List.of(Buttons.of(button + "-row", HubButton.of(button, TEXT))))
                .onClick(this::remember);
    }

    private static HubExtension adding(String id, String page, String element) {
        return HubExtension.of(id, page).adding(who -> List.of(heading(element)));
    }

    private static HubElement heading(String id) {
        return Heading.of(id, TEXT);
    }

    private List<String> shown(String page) {
        return pages.content(guest.id(), page).value().stream()
                .map(HubElement::id)
                .toList();
    }

    private HubView hubOf(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of()).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }
}
