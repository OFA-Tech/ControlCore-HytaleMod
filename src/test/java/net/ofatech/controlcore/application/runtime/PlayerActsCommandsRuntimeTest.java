package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerActsApi;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.application.players.CommandChecks;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement.Buttons;
import net.ofatech.controlcore.domain.model.hub.HubView;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.keys.Key;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.keys.KeySignal;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Part 2 of "may this player act?": the commands a stopped player types or binds to a key. */
class PlayerActsCommandsRuntimeTest extends RuntimeTestBase {

    private static final String MOONS = "acme:moons";
    private static final String SECRET = "SECRETWORD";

    private PlayerInfo admin;
    private PlayerInfo friend;
    private PlayerActsApi acts;
    private Mod mod;

    private static final class Mod implements PlayerGuard {
        final Map<PlayerId, Set<PlayerAct>> stops = new ConcurrentHashMap<>();
        final AtomicInteger asked = new AtomicInteger();
        volatile boolean throwing;
        volatile boolean answeringNull;
        volatile String reason;

        @Override
        public Boolean mayAct(PlayerId player, PlayerAct act) {
            asked.incrementAndGet();
            if (throwing) {
                throw new IllegalStateException("broken moon");
            }
            if (answeringNull) {
                return null;
            }
            return !stops.getOrDefault(player, Set.of()).contains(act);
        }

        @Override
        public Optional<String> reason(PlayerId player, PlayerAct act) {
            return Optional.ofNullable(reason);
        }
    }

    @BeforeEach
    void start() {
        platform.commandPaths.command("help", "?");
        platform.commandPaths.command("home", "h");
        platform.commandPaths.command("spawn");
        platform.commandPaths.command("msg");
        var ghost = platform.commandPaths.command("ghost", "g");
        ghost.sub("return", "r");
        ghost.sub("watch");
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        friend = platform.players.join("Friend");
        platform.deniedNodesFor.put(friend.id(), List.of("settings", "admin"));
        acts = ControlCoreApi.get().playerActs();
        mod = guard(MOONS, "ghost return");
        mod.stops.put(friend.id(), Set.of(PlayerAct.COMMAND));
    }

    private Mod guard(String modId, String... wayOut) {
        Mod guard = new Mod();
        acts.guard(modId, guard, Set.of(wayOut));
        return guard;
    }

    private boolean types(PlayerInfo player, String command) {
        return platform.commandGate.types(player.id(), "/" + command);
    }

    @Test
    void aStoppedPlayerRunsOnlyWhatIsListed() {
        assertThat(types(friend, "home")).isFalse();
        assertThat(types(friend, "spawn now")).isFalse();
        assertThat(types(friend, "help")).isTrue();
        assertThat(types(friend, "help home")).isTrue();
        assertThat(types(friend, "ghost return")).isTrue();
    }

    @Test
    void aPlayerNobodyStoppedRunsAnything() {
        mod.stops.clear();

        assertThat(types(friend, "home")).isTrue();
        assertThat(types(friend, "ghost")).isTrue();
    }

    @Test
    void aStopForAnotherActLeavesCommandsAlone() {
        mod.stops.put(friend.id(), Set.of(PlayerAct.CLAIM_TRUST, PlayerAct.TRAVEL, PlayerAct.MESSAGE));

        assertThat(types(friend, "home")).isTrue();
    }

    @Test
    void aliasesCapitalsAndSlashesAreTheSameCommand() {
        assertThat(types(friend, "h")).isFalse();
        assertThat(types(friend, "HOME")).isFalse();
        assertThat(types(friend, "?")).isTrue();
        assertThat(types(friend, "HELP")).isTrue();
    }

    @Test
    void aSubcommandAndItsAliasesFollowTheirParent() {
        assertThat(types(friend, "g r")).isTrue();
        assertThat(types(friend, "GHOST RETURN now")).isTrue();
        assertThat(types(friend, "g R")).isTrue();
        assertThat(types(friend, "ghost"))
                .as("a path does not allow its parent")
                .isFalse();
        assertThat(types(friend, "ghost watch")).isFalse();
        assertThat(types(friend, "ghost nothing")).isFalse();
    }

    @Test
    void anEntryAllowsTheCommandAndEverythingUnderIt() {
        set("stopped-player-commands", "ghost");

        assertThat(types(friend, "ghost")).isTrue();
        assertThat(types(friend, "g watch")).isTrue();
        assertThat(types(friend, "ghost return")).isTrue();
        assertThat(types(friend, "help")).as("the list replaces the default").isFalse();
    }

    @Test
    void anEntryWrittenWithAnAliasOrCapitalsMeansTheCommand() {
        set("stopped-player-commands", "/G, HELP");

        assertThat(types(friend, "ghost watch")).isTrue();
        assertThat(types(friend, "?")).isTrue();
        assertThat(types(friend, "home")).isFalse();
    }

    @Test
    void aSubcommandThatIsNotThereDoesNotOpenItsParent() {
        set("stopped-player-commands", "ghost typo");

        assertThat(types(friend, "ghost")).isFalse();
        assertThat(types(friend, "ghost watch")).isFalse();
    }

    @Test
    void anOptionBeforeASubcommandEndsThePathSoItCanOnlyRefuse() {
        assertThat(types(friend, "ghost --x return")).isFalse();
        set("stopped-player-commands", "ghost");
        assertThat(types(friend, "ghost --x return")).isTrue();
    }

    @Test
    void anUnknownCommandGoesToHytale() {
        assertThat(types(friend, "nosuchcommand now")).isTrue();
        assertThat(types(friend, "")).isTrue();
    }

    @Test
    void everyStoppingGuardsWayOutIsOpenAndNoOtherGuardsIs() {
        Mod second = guard("acme:stars", "spawn");
        second.stops.put(friend.id(), Set.of(PlayerAct.COMMAND));
        Mod bystander = guard("acme:clouds", "home");
        bystander.stops.put(friend.id(), Set.of(PlayerAct.TRAVEL));

        assertThat(types(friend, "ghost return")).isTrue();
        assertThat(types(friend, "spawn")).isTrue();
        assertThat(types(friend, "home"))
                .as("a guard that does not stop commands opens nothing")
                .isFalse();

        second.stops.clear();
        assertThat(types(friend, "spawn")).as("an exit closes with its guard").isFalse();
    }

    @Test
    void aGuardWithNoWayOutIsAccepted() {
        Mod bare = new Mod();
        bare.stops.put(friend.id(), Set.of(PlayerAct.COMMAND));
        acts.guard("acme:bare", bare, Set.of());
        mod.stops.clear();

        assertThat(types(friend, "home")).isFalse();
        assertThat(types(friend, "help")).isTrue();
    }

    @Test
    void anAdminIsNeverStoppedAndConsoleSenderNeverAsks() {
        mod.stops.put(admin.id(), Set.of(PlayerAct.COMMAND));

        assertThat(types(admin, "home")).isTrue();
        assertThat(acts.may(admin.id(), PlayerAct.COMMAND)).isTrue();
    }

    @Test
    void aBrokenGuardLetsTheCommandThroughAndLogsOnceWithoutText() {
        mod.throwing = true;

        assertThat(types(friend, "msg Bob " + SECRET)).isTrue();
        assertThat(types(friend, "msg Bob " + SECRET)).isTrue();
        mod.throwing = false;
        mod.answeringNull = true;
        assertThat(types(friend, "msg Bob " + SECRET)).isTrue();

        assertThat(platform.log.lines).noneMatch(line -> line.contains(SECRET));
        assertThat(platform.log.lines.stream().filter(line -> line.contains(MOONS)))
                .as("once per mod, until its guard works again")
                .hasSize(1);
    }

    @Test
    void aCommandThatCannotBePlacedGoesThroughAndNoLogHoldsTheTypedText() {
        platform.commandPaths.failing = new IllegalStateException("cannot read " + SECRET);

        assertThat(types(friend, "msg Bob " + SECRET)).isTrue();
        assertThat(types(friend, "msg Bob " + SECRET)).isTrue();

        assertThat(platform.log.lines).noneMatch(line -> line.contains(SECRET));
        assertThat(platform.log.lines.stream().filter(line -> line.contains("Could not place")))
                .hasSize(1);
    }

    @Test
    void aRefusedCommandIsNotLogged() {
        assertThat(types(friend, "msg Bob " + SECRET)).isFalse();

        assertThat(platform.log.lines).noneMatch(line -> line.contains(SECRET));
    }

    @Test
    void theTextSaysNoGivesTheReasonAndTheWayOutOncePerFewSeconds() {
        mod.reason = "You are a ghost.\nGo back.";

        types(friend, "home");
        types(friend, "home");
        assertThat(platform.messenger.textsTo(friend.id()))
                .containsExactly("You can't do that right now. You are a ghost. Go back. You can use: /ghost return");

        platform.clock.now = platform.clock.now.plusSeconds(4);
        types(friend, "home");
        assertThat(platform.messenger.textsTo(friend.id())).hasSize(2);
    }

    @Test
    void thePlayerGetsNoReasonWhenTheGuardGaveNone() {
        types(friend, "home");

        assertThat(platform.messenger.textsTo(friend.id()))
                .containsExactly("You can't do that right now. You can use: /ghost return");
    }

    @Test
    void aPlayerWhoLeavesIsToldAgainOnReturn() {
        types(friend, "home");
        platform.connectedPublisher.publish(new PlayerLeft(friend));
        types(friend, "home");

        assertThat(platform.messenger.textsTo(friend.id())).hasSize(2);
    }

    @Test
    void anEntryDoesNotOpenAnotherCommandThatStartsWithItsName() {
        platform.commandPaths.command("ghostly");
        set("stopped-player-commands", "ghost");

        assertThat(types(friend, "ghostly")).isFalse();
        assertThat(types(friend, "ghost")).isTrue();
    }

    @Test
    void aWayOutWrittenWithASlashCapitalsAndSpacesMeansTheSamePath() {
        mod.stops.clear();
        Mod untidy = guard("acme:stars", "  /GHOST   Watch ");
        untidy.stops.put(friend.id(), Set.of(PlayerAct.COMMAND));

        assertThat(types(friend, "ghost watch")).isTrue();
        assertThat(types(friend, "ghost return")).isFalse();
    }

    @Test
    void aWayOutIsShownToThePlayerAsOneCleanLowerCaseCommand() {
        mod.stops.clear();
        Mod untidy = guard("acme:stars", "  /GHOST   Watch ");
        untidy.stops.put(friend.id(), Set.of(PlayerAct.COMMAND));

        types(friend, "home");

        assertThat(platform.messenger.textsTo(friend.id()))
                .containsExactly("You can't do that right now. You can use: /ghost watch");
    }

    @Test
    void anAllowedCommandSaysNothing() {
        types(friend, "help");

        assertThat(platform.messenger.textsTo(friend.id())).isEmpty();
    }

    @Test
    void anIgnoredModStopsNobodyAndIsNotAsked() {
        set("player-checks-ignored-mods", MOONS);
        int before = mod.asked.get();

        assertThat(types(friend, "home")).isTrue();
        assertThat(mod.asked).hasValue(before);
    }

    @Test
    void theStoppedCommandsSettingStartsWithHelpOnly() {
        assertThat(ControlCoreApi.get()
                        .settings()
                        .read(SettingId.of("controlcore:stopped-player-commands"), Optional.empty())
                        .value()
                        .value())
                .isEqualTo("help");
    }

    @Test
    void aBoundKeyIsStoppedLikeATypedCommand() {
        ControlCoreApi.get()
                .keymaps()
                .register(KeyAction.of("homes", "home").command("/home").defaultKeys(Key.R));
        ControlCoreApi.get()
                .keymaps()
                .register(KeyAction.of("ghosts", "back").command("ghost return").defaultKeys(Key.Q));

        platform.input.press(friend.id(), KeySignal.ABILITY_3);
        assertThat(platform.commandRunner.runs).isEmpty();
        platform.clock.now = platform.clock.now.plusSeconds(1);
        platform.input.press(friend.id(), KeySignal.ABILITY_1);
        assertThat(platform.commandRunner.runs).extracting(run -> run.command()).containsExactly("ghost return");

        mod.stops.clear();
        platform.clock.now = platform.clock.now.plusSeconds(1);
        platform.input.press(friend.id(), KeySignal.ABILITY_3);
        assertThat(platform.commandRunner.runs)
                .extracting(run -> run.command())
                .containsExactly("ghost return", "home");
    }

    // Shortcuts run only for admins (ShortcutService.mayManage is isAdmin), and an admin is never stopped from a
    // command. Both places that run one are tried: by name from the API, and by the button on the Home page.
    @Test
    void aShortcutIsCheckedInBothPlacesItRunsACommandAsThePlayer() throws Exception {
        ControlCoreApi.get().hub().shortcuts().add(Shortcut.of("Home", "home"));
        List<String> asked = new java.util.concurrent.CopyOnWriteArrayList<>();
        var field = net.ofatech.controlcore.application.hub.ShortcutService.class.getDeclaredField("checks");
        field.setAccessible(true);
        field.set(service(net.ofatech.controlcore.application.hub.ShortcutService.class), (CommandChecks)
                (who, command) -> {
                    asked.add(who.equals(admin.id()) + ":" + command);
                    return false;
                });

        assertThat(ControlCoreApi.get()
                        .hub()
                        .shortcuts()
                        .run(admin.id(), "Home")
                        .isFailure())
                .isTrue();
        openHome(admin).click("controlcore:home", "", homeButtons(admin).getFirst(), Optional.empty());

        assertThat(asked).containsExactly("true:home", "true:home");
        assertThat(platform.commandRunner.runs).isEmpty();
    }

    @Test
    void aShortcutOfAnAdminStillRunsInBothPlaces() {
        mod.stops.put(admin.id(), Set.of(PlayerAct.COMMAND));
        ControlCoreApi.get().hub().shortcuts().add(Shortcut.of("Home", "home"));

        assertThat(ControlCoreApi.get()
                        .hub()
                        .shortcuts()
                        .run(admin.id(), "Home")
                        .isSuccess())
                .isTrue();
        var hub = openHome(admin);
        hub.click("controlcore:home", "", homeButtons(admin).getFirst(), Optional.empty());

        assertThat(platform.commandRunner.runs).extracting(run -> run.command()).containsExactly("home", "home");
    }

    private HubView openHome(PlayerInfo player) {
        assertThat(platform.commands
                        .run("cc-hub", player, Map.of("page", "controlcore:home"))
                        .isSuccess())
                .isTrue();
        return platform.controlPanel.lastContent.hub();
    }

    private List<String> homeButtons(PlayerInfo player) {
        return openHome(player).current().elements().stream()
                .filter(Buttons.class::isInstance)
                .map(Buttons.class::cast)
                .flatMap(buttons -> buttons.buttons().stream())
                .map(HubButton::id)
                .filter(id -> id.startsWith("shortcut:"))
                .toList();
    }

    private static void set(String key, String value) {
        Result<?> result =
                ControlCoreApi.get().settings().write(SettingId.of("controlcore:" + key), Optional.empty(), value);
        assertThat(result.isSuccess())
                .as(() -> result.isFailure() ? result.error().code() : "ok")
                .isTrue();
    }
}
