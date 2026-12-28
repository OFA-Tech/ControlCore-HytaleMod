package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.ofatech.controlcore.api.ClaimsApi;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.hub.HubMenu;
import net.ofatech.controlcore.domain.event.HubButtonPressed;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.hub.HubElement;
import net.ofatech.controlcore.domain.model.hub.HubElement.CardGrid;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin.Spot;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The claim commands and the Land page. */
class LandRuntimeTest extends RuntimeTestBase {

    private static final String PAGE = "controlcore:land";
    private static final String WORLD = "default";

    private PlayerInfo admin;
    private PlayerInfo owner;
    private PlayerInfo friend;
    private ClaimsApi claims;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        owner = normal("Owner");
        friend = normal("Friend");
        claims = ControlCoreApi.get().claims();
    }

    @Test
    void aClaimGrowsWithTheChunkNextToIt() {
        assertThat(run("cc-claim", owner)).contains("claim-1 now has 1 chunk.");
        standIn(owner, 1, 0);
        assertThat(run("cc-claim", owner)).contains("claim-1", "2");
        standIn(owner, 9, 9);
        assertThat(run("cc-claim", owner)).contains("claim-2");

        assertThat(claims.of(owner.id()))
                .extracting(claim -> claim.name() + " " + claim.chunks().size())
                .containsExactlyInAnyOrder("claim-1 2", "claim-2 1");
    }

    @Test
    void aNameSaysWhichClaimAndUnclaimAsksTwice() {
        run("cc-claim", owner, Map.of("name", "base"));
        standIn(owner, 5, 5);
        run("cc-claim", owner, Map.of("name", "BASE"));
        assertThat(claims.of(owner.id()))
                .singleElement()
                .satisfies(claim -> assertThat(claim.chunks()).hasSize(2));

        assertThat(run("cc-unclaim", owner)).contains("--confirm=confirm");
        assertThat(claims.at(WORLD, 160, 160)).isPresent();
        run("cc-unclaim", owner, Map.of("confirm", "confirm"));
        assertThat(claims.at(WORLD, 160, 160)).isEmpty();
        standIn(owner, 0, 0);
        run("cc-unclaim", owner);
        run("cc-unclaim", owner, Map.of("confirm", "confirm"));
        assertThat(claims.of(owner.id())).isEmpty();
    }

    @Test
    void theOwnerNamesTrustsOpensAndDeletes() {
        run("cc-claim", owner);
        run("cc-claim-name", owner, Map.of("claim", "claim-1", "name", "My base"));
        run("cc-claim-trust", owner, Map.of("claim", "my base", "player", "Friend", "level", "build"));
        run("cc-claim-open", owner, Map.of("claim", "My base", "open", true));

        Claim claim = claims.of(owner.id()).getFirst();
        assertThat(claim.trusted()).containsEntry(friend.id(), Trust.BUILD);
        assertThat(claim.openToUse()).isTrue();
        assertThat(run("cc-claims", owner)).contains("My base", "x 0..31, z 0..31", "1", "16");
        assertThat(run("cc-claim-here", friend)).contains("My base", "Owner");

        run("cc-claim-untrust", owner, Map.of("claim", "My base", "player", "Friend"));
        assertThat(claims.of(owner.id()).getFirst().trusted()).isEmpty();
        assertThat(run("cc-claim-delete", owner, Map.of("claim", "My base"))).contains("--confirm=confirm");
        assertThat(claims.of(owner.id())).hasSize(1);
        run("cc-claim-delete", owner, Map.of("claim", "My base", "confirm", "confirm"));
        assertThat(claims.of(owner.id())).isEmpty();
    }

    @Test
    void whatOnlyAdminsMayDoIsRefusedToOthers() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id().substring(0, 8);

        assertThat(refused("cc-claims", friend, Map.of("all", true))).isTrue();
        assertThat(refused("cc-claim-give", owner, Map.of("claim", id, "player", "Friend", "confirm", "confirm")))
                .isTrue();
        assertThat(refused("cc-claim-delete", friend, Map.of("claim", id, "confirm", "confirm")))
                .isTrue();
        run("cc-claim-limit", friend, Map.of("player", "Friend", "chunks", 500));
        assertThat(refused("cc-claim-admin", friend, Map.of("on", true))).isTrue();
        assertThat(refused("cc-claims-accept", friend, Map.of("confirm", "confirm")))
                .isTrue();
        standIn(friend, 3, 3);
        assertThat(refused("cc-claim", friend, Map.of("server", true))).isTrue();

        assertThat(claims.limit(friend.id())).isEqualTo(16);
        assertThat(claims.of(owner.id())).hasSize(1);
    }

    @Test
    void anAdminSeesAllMovesALimitAndGivesAway() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id().substring(0, 8);
        run("cc-claim-limit", admin, Map.of("player", "Owner", "chunks", 0));
        platform.connectedPublisher.publish(new PlayerJoined(owner));
        platform.connectedPublisher.publish(new PlayerLeft(owner));
        platform.players.leave(owner);
        platform.clock.now = platform.clock.now.plus(Duration.ofDays(61));

        assertThat(run("cc-claims", admin, Map.of("all", true)))
                .contains("claim-1", "Owner", "over its limit", "60 days");
        platform.blocks.gone.add(WORLD);
        assertThat(run("cc-claims", admin, Map.of("all", true))).contains("world is gone");
        platform.blocks.gone.clear();

        run("cc-claim-give", admin, Map.of("claim", id, "player", "Friend", "confirm", "confirm"));
        assertThat(claims.of(friend.id())).hasSize(1);
        standIn(admin, 7, 7);
        run("cc-claim", admin, Map.of("server", true, "name", "spawn"));
        assertThat(claims.at(WORLD, 224, 224).orElseThrow().owner()).isEmpty();
    }

    @Test
    void anAdminTakingAnothersClaimKeepsTheFileFromBefore() {
        run("cc-claim", owner, Map.of("name", "base"));
        run("cc-claim", friend, Map.of("name", "hut", "confirm", "confirm"));
        run("cc-claim-delete", owner, Map.of("claim", "base", "confirm", "confirm"));
        assertThat(copiesBeforeAdmin()).isEmpty();

        run("cc-claim", owner, Map.of("name", "farm"));
        String id = claims.of(owner.id()).getFirst().id().substring(0, 8);
        run("cc-claim-delete", admin, Map.of("claim", id, "confirm", "confirm"));

        assertThat(copiesBeforeAdmin())
                .singleElement()
                .satisfies(copy -> assertThat(copy).content().contains("farm"));
    }

    private List<Path> copiesBeforeAdmin() {
        try (var files = java.nio.file.Files.list(platform.claimFile.getParent())) {
            return files.filter(path -> path.getFileName()
                            .toString()
                            .startsWith(platform.claimFile.getFileName() + ".before-admin"))
                    .toList();
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    @Test
    void thePageClaimsChangesAndAsksTwiceBeforeDeleting() {
        HubView hub = open(owner);
        assertThat(tabs()).contains(ControlPanelTab.LAND);
        assertThat(texts(hub)).anySatisfy(said -> assertThat(said).contains("fire", "flowing liquids"));

        assertThat(click(owner, hub, "claim-here", null).notice()).contains("claim-1");
        String id = claims.of(owner.id()).getFirst().id();
        click(owner, hub, id, null);
        click(owner, hub, "rename:" + id, "Farm");
        click(owner, hub, "build:" + id, "Friend");
        click(owner, hub, "open:" + id, "true");

        Claim claim = claims.of(owner.id()).getFirst();
        assertThat(claim.name()).isEqualTo("Farm");
        assertThat(claim.trusted()).containsEntry(friend.id(), Trust.BUILD);
        assertThat(claim.openToUse()).isTrue();
        assertThat(ControlCoreApi.get().history().list(Optional.of(HistoryApi.Kind.CLAIM), "", 9))
                .allSatisfy(change -> assertThat(change.toString()).contains("Owner"));

        click(owner, hub, "untrust:" + id + "/" + friend.id(), null);
        assertThat(claims.of(owner.id()).getFirst().trusted()).isEmpty();
        click(owner, hub, "delete:" + id, null);
        assertThat(claims.of(owner.id())).hasSize(1);
        click(owner, hub, "delete:" + id, null);
        assertThat(claims.of(owner.id())).isEmpty();
    }

    @Test
    void thePageHasTheAdminsControlsOnlyForAdmins() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id();

        HubView plain = open(friend);
        assertThat(ids(plain)).doesNotContain("admin-mode", "server-row", "all", "limit-player", "limit-chunks");

        HubView hub = open(admin);
        assertThat(ids(hub)).contains("admin-mode", "search", "server-row", "all", "limit-player", "limit-chunks");
        click(admin, hub, id, null);
        click(admin, hub, "limit:" + id, "40");
        assertThat(claims.limit(owner.id())).isEqualTo(40);
        click(admin, hub, "give:" + id, "Friend");
        click(admin, hub, "give-now:" + id + "/Friend", null);
        assertThat(claims.of(friend.id())).isEmpty();
        click(admin, hub, "give-now:" + id + "/Friend", null);
        assertThat(claims.of(friend.id())).hasSize(1);
    }

    @Test
    void thePageClaimsUnderAChosenNameAndSaysWhichClaimToGrow() {
        run("cc-claim", owner, Map.of("name", "base"));
        standIn(owner, 2, 0);
        run("cc-claim", owner, Map.of("name", "farm"));
        standIn(owner, 1, 0);
        HubView hub = open(owner);

        assertThat(click(owner, hub, "claim-here", null).notice()).contains("--name");
        assertThat(claims.of(owner.id())).extracting(Claim::name).containsExactlyInAnyOrder("base", "farm");

        click(owner, hub, "claim-name", "BASE");
        assertThat(click(owner, hub, "claim-here", null).notice()).contains("base", "2");
        assertThat(claims.at(WORLD, 32, 0).orElseThrow().name()).isEqualTo("base");

        standIn(owner, 1, 1);
        click(owner, hub, "claim-name", "garden");
        click(owner, hub, "claim-here", null);
        assertThat(claims.at(WORLD, 32, 32).orElseThrow().name()).isEqualTo("garden");

        click(owner, hub, "claim-name", "");
        standIn(owner, 8, 8);
        click(owner, hub, "claim-here", null);
        assertThat(claims.at(WORLD, 256, 256).orElseThrow().name()).isEqualTo("claim-1");
    }

    @Test
    void theChosenNameIsAlsoUsedForAServerClaim() {
        standIn(admin, 7, 7);
        HubView hub = open(admin);

        click(admin, hub, "claim-name", "spawn");
        click(admin, hub, "server-claim", null);

        assertThat(claims.at(WORLD, 224, 224).orElseThrow()).satisfies(claim -> {
            assertThat(claim.name()).isEqualTo("spawn");
            assertThat(claim.owner()).isEmpty();
        });
    }

    @Test
    void anyPlayerSearchesTheirOwnClaims() {
        run("cc-claim", owner, Map.of("name", "base"));
        standIn(owner, 5, 5);
        run("cc-claim", owner, Map.of("name", "farm"));
        String base = idOf("base");
        String farm = idOf("farm");
        HubView hub = open(owner);

        assertThat(ids(hub)).contains("search");
        assertThat(cards(hub)).containsExactlyInAnyOrder(base, farm);
        click(owner, hub, "search", "FAR");
        assertThat(cards(hub)).containsExactly(farm);
        click(owner, hub, "search", "nothing like it");
        assertThat(cards(hub)).isEmpty();
        click(owner, hub, "search", "");
        assertThat(cards(hub)).containsExactlyInAnyOrder(base, farm);
    }

    @Test
    void anAdminSetsALimitForAPlayerByNameWhoHasNoClaim() {
        HubView hub = open(admin);

        click(admin, hub, "limit-player", "Friend");
        assertThat(click(admin, hub, "limit-chunks", "40").notice()).contains("Friend", "40");
        assertThat(claims.limit(friend.id())).isEqualTo(40);
        click(admin, hub, "limit-chunks", "");
        assertThat(claims.limit(friend.id())).isEqualTo(16);
        assertThat(click(admin, hub, "limit-chunks", "many").notice()).isNotEmpty();
        click(admin, hub, "limit-player", "Nobody Of That Name");
        assertThat(click(admin, hub, "limit-chunks", "40").notice()).isNotEmpty();
        assertThat(claims.limit(friend.id())).isEqualTo(16);
    }

    @Test
    void aPlayerWhoPressesTheLimitControlsOfAnAdminChangesNothing() {
        HubView hub = open(friend);

        click(friend, hub, "limit-player", "Friend");
        click(friend, hub, "limit-chunks", "500");

        assertThat(claims.limit(friend.id())).isEqualTo(16);
    }

    @Test
    void anAdminWhoLosesTheRightChangesNothingOnThePage() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id();
        HubView hub = open(admin);
        click(admin, hub, id, null);
        platform.deniedNodesFor.put(admin.id(), platform.deniedNodesFor.get(friend.id()));

        click(admin, hub, "limit:" + id, "40");

        assertThat(claims.limit(owner.id())).isEqualTo(16);
    }

    @Test
    void noModHearsWhichButtonsOfTheLandPageWerePressed() {
        var heard = new ArrayList<HubButtonPressed>();
        ControlCoreApi.get().events().subscribe(HubButtonPressed.class, heard::add);
        HubView hub = open(owner);

        click(owner, hub, "claim-here", null);
        String id = claims.of(owner.id()).getFirst().id();
        click(owner, hub, id, null);
        click(owner, hub, "build:" + id, "Friend");

        assertThat(heard).isEmpty();
    }

    @Test
    void trustIsTakenFromSomebodyTheServerDoesNotKnow() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id();
        PlayerId gone = PlayerId.of(UUID.randomUUID());
        claims.trust(id, gone, Trust.BUILD);

        HubView hub = open(owner);
        click(owner, hub, id, null);
        click(owner, hub, "untrust:" + id + "/" + gone, null);
        assertThat(claims.of(owner.id()).getFirst().trusted()).isEmpty();

        claims.trust(id, gone, Trust.BUILD);
        run("cc-claim-untrust", owner, Map.of("claim", "claim-1", "player", gone.toString()));
        assertThat(claims.of(owner.id()).getFirst().trusted()).isEmpty();
    }

    @Test
    void givingUpNeverTouchesAnotherPlayersClaim() {
        run("cc-claim", owner);

        run("cc-unclaim", admin);
        assertThat(run("cc-unclaim", admin, Map.of("confirm", "confirm"))).contains("NoneHere");
        HubView hub = open(admin);
        click(admin, hub, "unclaim-here", null);
        assertThat(ids(hub)).noneMatch(element -> element.startsWith("unclaim" + "-now"));

        assertThat(claims.of(owner.id())).hasSize(1);
    }

    @Test
    void confirmingOnOtherLandAsksAgain() {
        run("cc-claim", owner, Map.of("name", "base"));
        standIn(owner, 9, 9);
        run("cc-claim", owner, Map.of("name", "farm"));

        assertThat(run("cc-unclaim", owner)).contains("farm", "x 288..319");
        standIn(owner, 0, 0);
        assertThat(run("cc-unclaim", owner, Map.of("confirm", "confirm"))).contains("base", "--confirm=confirm");

        assertThat(claims.of(owner.id())).hasSize(2);
    }

    @Test
    void thePageNamesTheChunkItWouldGiveUp() {
        run("cc-claim", owner, Map.of("name", "base"));
        String id = claims.of(owner.id()).getFirst().id();
        HubView hub = open(owner);
        click(owner, hub, "unclaim-here", null);
        assertThat(claims.of(owner.id())).hasSize(1);
        standIn(owner, 9, 9);

        click(owner, hub, "unclaim-now:" + id + "/0/0", null);

        assertThat(claims.of(owner.id())).isEmpty();
    }

    @Test
    void oneClaimTrustsOnlySoMany() {
        run("cc-set", admin, Map.of("id", "controlcore:claim-trusted", "value", "1"));
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id();
        assertThat(claims.trust(id, friend.id(), Trust.USE).isSuccess()).isTrue();

        assertThat(claims.trust(id, admin.id(), Trust.USE).isSuccess()).isFalse();
        assertThat(claims.trust(id, friend.id(), Trust.BUILD).isSuccess()).isTrue();
        assertThat(claims.untrust(id, friend.id()).isSuccess()).isTrue();
    }

    @Test
    void namesWithHiddenCharactersAreRefused() {
        run("cc-claim", owner);
        String id = claims.of(owner.id()).getFirst().id();

        for (String name : List.of("a\nb", "a\u0007b", "a\u202Eb", "a\u2028b")) {
            assertThat(claims.rename(id, name).isSuccess()).as(name).isFalse();
        }
        // The file is still read with such a name in it.
        assertThat(Claim.validName("a\u202Eb")).isTrue();
    }

    @Test
    void workThatFailsIsSaid() {
        platform.admin.spotFails = true;

        assertThat(run("cc-claim-here", owner)).contains("refused: Claims.Failed");
    }

    @Test
    void aNormalPlayerLearnsNoNamesFromTheLimitCommand() {
        assertThat(run("cc-claim-limit", friend, Map.of("player", "Nobody"))).contains("refused: Claims.OnlyAdmins");
    }

    @Test
    void theOldButtonDoesNotTakeAChunkFromTheClaimsNewOwner() {
        run("cc-claim", admin, Map.of("name", "base"));
        String id = claims.of(admin.id()).getFirst().id();
        HubView hub = open(admin);
        click(admin, hub, "unclaim-here", null);
        assertThat(claims.transfer(id, owner.id()).isSuccess()).isTrue();

        click(admin, hub, "unclaim-now:" + id + "/0/0", null);

        assertThat(claims.of(owner.id())).hasSize(1);
    }

    @Test
    void aQuestionAboutGivingUpRunsOut() {
        run("cc-claim", owner);
        run("cc-unclaim", owner);
        platform.clock.now = platform.clock.now.plusSeconds(11);

        assertThat(run("cc-unclaim", owner, Map.of("confirm", "confirm"))).contains("--confirm=confirm");
        assertThat(claims.of(owner.id())).hasSize(1);
    }

    private String idOf(String claimName) {
        return claims.of(owner.id()).stream()
                .filter(claim -> claim.name().equals(claimName))
                .findFirst()
                .orElseThrow()
                .id();
    }

    private PlayerInfo normal(String name) {
        PlayerInfo player = platform.players.join(name);
        platform.deniedNodesFor.put(
                player.id(),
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
        return player;
    }

    private void standIn(PlayerInfo player, int chunkX, int chunkZ) {
        platform.admin.spots.put(player.id(), new Spot(WORLD, chunkX * 32 + 1.5, 64, chunkZ * 32 + 1.5));
    }

    private String run(String command, PlayerInfo player) {
        return run(command, player, Map.of());
    }

    private String run(String command, PlayerInfo player, Map<String, Object> args) {
        int before = platform.messenger.sent.size();
        var result = platform.commands.run(command, player, args);
        String answer = result.fold(reply -> reply.text().orElse(""), error -> "refused: " + error.code());
        return answer + platform.messenger.sent.subList(before, platform.messenger.sent.size());
    }

    private boolean refused(String command, PlayerInfo player, Map<String, Object> args) {
        String said = run(command, player, args);
        return said.startsWith("refused") || said.contains("allowed") || said.contains("no such claim");
    }

    private HubView open(PlayerInfo player) {
        assertThat(platform.commands.run("cc-hub", player, Map.of("page", PAGE)).isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private List<ControlPanelTab> tabs() {
        return HubMenu.tabs(platform.controlPanel.lastRequest, platform.controlPanel.lastContent);
    }

    /** The panel wraps every click like this, and History takes the name from it. */
    private static HubView.View click(PlayerInfo player, HubView hub, String elementId, String value) {
        HubView.View now = hub.current();
        HubView.View[] after = new HubView.View[1];
        ChangeContext.fromPanel(
                player.id(),
                player.name(),
                () -> after[0] = hub.click(now.pageId(), now.cardId(), elementId, Optional.ofNullable(value))
                        .orElseThrow());
        return after[0];
    }

    private static List<String> ids(HubView hub) {
        return hub.current().elements().stream().map(HubElement::id).toList();
    }

    private List<String> texts(HubView hub) {
        return hub.current().elements().stream()
                .filter(HubElement.Paragraph.class::isInstance)
                .map(line -> words(((HubElement.Paragraph) line).text()))
                .toList();
    }

    private String words(Text text) {
        return platform.controlPanel.lastContent.translator().translate(text);
    }

    private static List<String> cards(HubView hub) {
        return hub.current().elements().stream()
                .filter(CardGrid.class::isInstance)
                .flatMap(grid -> ((CardGrid) grid).cards().stream())
                .map(HubElement.Card::id)
                .toList();
    }
}
