package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.model.hud.Overlay;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.result.Result;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class NotificationsRuntimeTest extends RuntimeTestBase {

    private PlayerInfo admin;

    @BeforeEach
    void startUp() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        platform.connectedPublisher.publish(new PlayerJoined(admin));
    }

    @Test
    void toastsStackUpToThreeAndExpire() {
        var notifications = ControlCoreApi.get().notifications();
        for (int i = 1; i <= 4; i++) {
            notifications.toast(admin.id(), "", "toast " + i, ToastLevel.SUCCESS, 5);
        }

        assertThat(overlay().toasts()).extracting(Overlay.Line::text).containsExactly("toast 2", "toast 3", "toast 4");
        assertThat(overlay().toastCorner()).isEqualTo(Overlay.TOP_RIGHT);

        platform.scheduler.runAll();
        assertThat(overlay().toasts()).isEmpty();
    }

    @Test
    void playersChooseWhereToastsAndWarningsGo() {
        pref("controlcore:toast-position", "Hytale notifications");
        pref("controlcore:warning-position", "Above the hotbar");
        var notifications = ControlCoreApi.get().notifications();

        notifications.toast(admin.id(), "Saved", "done", ToastLevel.INFO, 5);
        notifications.warning(admin.id(), "pvp", "PvP is on", ToastLevel.ERROR, 0);

        assertThat(platform.overlay.hytaleToasts).containsExactly("info:done");
        assertThat(overlay().toasts()).isEmpty();
        assertThat(overlay().warningPlace()).isEqualTo(Overlay.BOTTOM);
        assertThat(overlay().warnings()).extracting(Overlay.Line::text).containsExactly("PvP is on");
    }

    @Test
    void aToastShownByHytaleCannotBeTakenBackAndTheTakingBackDoesNothing() {
        pref("controlcore:toast-position", "Hytale notifications");
        var notifications = (net.ofatech.controlcore.application.automation.NotificationService)
                ControlCoreApi.get().notifications();

        Runnable dismiss = notifications.showToast(admin.id(), "Saved", "done", ToastLevel.INFO, 5);
        dismiss.run();
        platform.scheduler.runAll();

        assertThat(platform.overlay.hytaleToasts).containsExactly("info:done");
        assertThat(overlay().toasts()).isEmpty();
    }

    @Test
    void warningsForEveryoneReachLateJoinersUntilCleared() {
        var notifications = ControlCoreApi.get().notifications();
        notifications.warningAll("restart", "Restart in 10 minutes", ToastLevel.WARNING, 0);
        PlayerInfo bob = platform.players.join("Bob");
        platform.connectedPublisher.publish(new PlayerJoined(bob));

        assertThat(platform.overlay.shown.get(bob.id()).warnings())
                .extracting(Overlay.Line::text)
                .containsExactly("Restart in 10 minutes");

        notifications.clearWarningAll("restart");
        assertThat(overlay().warnings()).isEmpty();
        assertThat(platform.overlay.shown.get(bob.id()).warnings()).isEmpty();
    }

    @Test
    void turningTheHudElementOffHidesEverything() {
        pref("controlcore:hud.toasts", "false");

        ControlCoreApi.get().notifications().toast(admin.id(), "", "hidden", ToastLevel.INFO, 5);

        assertThat(overlay().empty()).isTrue();
    }

    @Test
    void situationRulesHideHudPartsByWorldModeAndCombat() {
        run(
                "cc-set",
                Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat, chat hide world:lobby"));
        var hud = ControlCoreApi.get().huds();

        assertThat(hud.isVisible(admin.id(), HudPart.COMPASS)).isTrue();
        platform.context.put(admin.id(), new PlayerContext.Context("lobby", "adventure", true));

        assertThat(hud.isVisible(admin.id(), HudPart.COMPASS)).isFalse();
        assertThat(hud.isVisible(admin.id(), HudPart.CHAT)).isFalse();
        assertThat(hud.isVisible(admin.id(), HudPart.HOTBAR)).isTrue();
    }

    @Test
    void theLastRuleThatFitsWinsAndAShowRuleCanUndoAHide() {
        run(
                "cc-set",
                Map.of(
                        "id",
                        "controlcore:hud-context-rules",
                        "value",
                        "compass hide combat, compass show mode:creative, chat hide mode:creative, nonsense"));
        var hud = ControlCoreApi.get().huds();

        platform.context.put(admin.id(), new PlayerContext.Context("default", "Adventure", true));
        assertThat(hud.isVisible(admin.id(), HudPart.COMPASS)).isFalse();
        assertThat(hud.isVisible(admin.id(), HudPart.CHAT)).isTrue();

        platform.context.put(admin.id(), new PlayerContext.Context("default", "Creative", true));
        assertThat(hud.isVisible(admin.id(), HudPart.COMPASS)).isTrue();
        assertThat(hud.isVisible(admin.id(), HudPart.CHAT)).isFalse();
    }

    @Test
    void oneClosingWorldDoesNotKeepTheOthersHudBehind() {
        PlayerInfo bob = platform.players.join("Bob");
        for (PlayerInfo closing : List.of(admin, bob)) {
            PlayerInfo fine = closing == admin ? bob : admin;
            platform.contextClosing.clear();
            platform.hiddenHud.clear();
            platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", true));
            platform.contextClosing.add(closing.id());

            run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));

            assertThat(platform.hiddenHud.get(fine.id())).contains(HudPart.COMPASS);
            platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", false));
            platform.scheduler.runAll();
            platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", true));
            platform.scheduler.runAll();
            assertThat(platform.hiddenHud.get(fine.id())).contains(HudPart.COMPASS);
            platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", false));
            platform.scheduler.runAll();
            assertThat(platform.hiddenHud.get(fine.id())).doesNotContain(HudPart.COMPASS);
            run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", ""));
        }
    }

    @Test
    void modsCanAskWhetherAPlayerIsInCombat() {
        var sessions = ControlCoreApi.get().sessions();
        assertThat(sessions.inCombat(admin.id())).isFalse();

        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));

        assertThat(sessions.inCombat(admin.id())).isTrue();
    }

    @Test
    void rulesShowToastsWarningsAndReactToCombat() {
        save(form("Fight", "combat-enter", "", "none", "", "toast-player", "error: Combat | You are in combat", ""));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));
        platform.scheduler.runAll();

        assertThat(platform.overlay.everToasted).containsExactly("error:You are in combat");
    }

    @Test
    void aFailingCombatRuleDoesNotLoseTheHudUpdateAndIsNotRunAgain() {
        save(form("Fight", "combat-enter", "", "none", "", "toast-player", "error: Combat | You are in combat", ""));
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.overlay.toastFails = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));

        platform.scheduler.runAll();
        platform.scheduler.runAll();

        assertThat(platform.hiddenHud.get(admin.id())).contains(HudPart.COMPASS);
        assertThat(platform.overlay.toastAttempts).isEqualTo(1);
    }

    @Test
    void aHudUpdateThatFailsIsTriedAgain() {
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.hudBroken = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));
        platform.scheduler.runAll();
        platform.hudBroken = false;

        platform.scheduler.runAll();

        assertThat(platform.hiddenHud.get(admin.id())).contains(HudPart.COMPASS);
        platform.hudBroken = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.hudBroken = false;
        platform.scheduler.runAll();
        assertThat(platform.hiddenHud.get(admin.id())).doesNotContain(HudPart.COMPASS);
    }

    @Test
    void leveledActionValuesAreParsed() {
        save(form("Clear", "join", "", "none", "", "clear-warning", "all", ""));
        Result<String> bad =
                view().save(Optional.empty(), form("Bad", "join", "", "none", "", "clear-warning", "Not ok!", ""));

        assertThat(bad.isFailure()).isTrue();
    }

    private Overlay overlay() {
        return platform.overlay.shown.get(admin.id());
    }

    private void pref(String id, String value) {
        run("cc-pref", Map.of("id", id, "value", value));
    }

    private void run(String command, Map<String, Object> args) {
        platform.commands.run(command, admin, args);
    }

    private void save(AutomationView.Form form) {
        Result<String> saved = view().save(Optional.empty(), form);
        assertThat(saved.isSuccess()).as(saved.toString()).isTrue();
    }

    private AutomationView view() {
        run("open-admin-config", Map.of());
        return platform.controlPanel.lastContent.automation().orElseThrow();
    }

    private static AutomationView.Form form(String... values) {
        List<String> v = List.of(values);
        List<AutomationView.Step> steps = new java.util.ArrayList<>();
        for (int i = 5; i + 1 < v.size(); i += 2) {
            steps.add(new AutomationView.Step(v.get(i), v.get(i + 1)));
        }
        return new AutomationView.Form(v.get(0), v.get(1), v.get(2), v.get(3), v.get(4), steps, v.getLast());
    }

    @Test
    void aHudUpdateTheWorldRefusesIsTriedAgain() {
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.hudRefuses = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));
        platform.scheduler.runAll();
        platform.hudRefuses = false;

        platform.scheduler.runAll();

        assertThat(platform.hiddenHud.get(admin.id())).contains(HudPart.COMPASS);
    }

    @Test
    void anOldHudAnswerDoesNotOverwriteANewerOne() {
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.hudLater = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));
        platform.scheduler.runAll();
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();

        // Not yet confirmed as hidden, so it still has to be shown again.
        assertThat(platform.hudShown).last().isEqualTo(Set.of(HudPart.COMPASS));

        platform.hudAnswers.getLast().complete(true);
        platform.hudAnswers.getFirst().complete(true);
        platform.hudLater = false;
        platform.hudShown.clear();
        platform.context.put(admin.id(), new PlayerContext.Context("default", "creative", false));
        platform.scheduler.runAll();

        assertThat(platform.hudShown).allMatch(Set::isEmpty);
    }

    @Test
    void anErrorForOnePlayerDoesNotEndTheRoundForTheOthers() {
        PlayerInfo bob = platform.players.join("Bob");
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        for (PlayerInfo broken : List.of(admin, bob)) {
            PlayerInfo fine = broken == admin ? bob : admin;
            for (var fault : List.of(platform.contextOverflows, platform.hudOverflows)) {
                platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", false));
                platform.context.put(broken.id(), new PlayerContext.Context("default", "adventure", false));
                platform.scheduler.runAll();
                fault.add(broken.id());
                platform.context.put(fine.id(), new PlayerContext.Context("default", "adventure", true));
                platform.context.put(broken.id(), new PlayerContext.Context("default", "adventure", true));

                platform.scheduler.runAll();

                assertThat(platform.hiddenHud.get(fine.id())).contains(HudPart.COMPASS);
                fault.clear();
            }
        }
    }

    @Test
    void twoUpdatesAtOnceReachTheWorldInTheirOrder() throws InterruptedException {
        var huds = ControlCoreApi.get().huds();
        var hold = new java.util.concurrent.CountDownLatch(1);
        platform.hudHold = hold;
        Thread hide = new Thread(() -> huds.setHidden(admin.id(), true));
        hide.start();
        assertThat(platform.hudEntered.await(5, java.util.concurrent.TimeUnit.SECONDS))
                .isTrue();
        Thread show = new Thread(() -> huds.setHidden(admin.id(), false));
        show.start();
        show.join(500);

        hold.countDown();
        hide.join(5000);
        show.join(5000);

        assertThat(platform.hiddenHud.get(admin.id())).isEmpty();
    }

    @Test
    void anAnswerForAPlayerWhoLeftLeavesNothingAndNobodyOfflineIsSentAnything() {
        var huds = ControlCoreApi.get().huds();
        platform.hudLater = true;
        huds.setHidden(admin.id(), true);
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        platform.players.leave(admin);
        platform.hudAnswers.getLast().complete(true);
        int sent = platform.hudShown.size();

        huds.setHidden(admin.id(), true);
        huds.setHidden(admin.id(), false);

        assertThat(platform.hudShown).hasSize(sent);
        platform.hudLater = false;
        platform.players.join("Admin");
        huds.setHidden(admin.id(), true);
        huds.setHidden(admin.id(), false);
        assertThat(platform.hiddenHud.get(admin.id())).isEmpty();
    }

    @Test
    void anAnswerArrivingAfterThePlayerLeftIsNotKeptForTheirNextVisit() {
        var huds = ControlCoreApi.get().huds();
        platform.hudLater = true;
        huds.setHidden(admin.id(), true);
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        platform.players.leave(admin);
        platform.hudAnswers.getLast().complete(true);
        platform.hudLater = false;
        platform.players.join("Admin");
        int sent = platform.hudShown.size();

        run("cc-set", Map.of("id", "controlcore:hud-rule.chat", "value", "Always shown"));

        assertThat(platform.hudShown).hasSize(sent);
    }

    @Test
    void whatWasHiddenBeforeThePlayerLeftIsNotShownAgainForTheirNextVisit() {
        var huds = ControlCoreApi.get().huds();
        huds.setHidden(admin.id(), true);
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        platform.players.leave(admin);
        platform.players.join("Admin");
        int sent = platform.hudShown.size();

        run("cc-set", Map.of("id", "controlcore:hud-rule.chat", "value", "Always shown"));

        assertThat(platform.hudShown).hasSize(sent);
    }

    @Test
    void aHudElementIsShownAgainWhenThePlayerComesBack() {
        List<String> calls = new java.util.ArrayList<>();
        ControlCoreApi.get()
                .huds()
                .register(net.ofatech.controlcore.domain.model.hud.HudElement.of("minimap", "map")
                        .onShow(player -> calls.add("show")));
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        platform.players.leave(admin);
        platform.players.join("Admin");

        platform.connectedPublisher.publish(new PlayerJoined(admin));

        assertThat(calls).containsExactly("show", "show");
    }

    @Test
    void aHudElementIsNotCalledForAPlayerWhoLeftWhileItWasBeingWorkedOut() {
        var huds = (net.ofatech.controlcore.application.hud.HudService)
                ControlCoreApi.get().huds();
        List<String> calls = new java.util.ArrayList<>();
        var element = net.ofatech.controlcore.domain.model.hud.HudElement.of("minimap", "map")
                .onShow(player -> calls.add("show"))
                .onHide(player -> calls.add("hide"));
        huds.register(element);
        String key = net.ofatech.controlcore.application.settings.SettingsRegistry.PLAYER_KEY_PREFIX
                + element.preferenceId();
        platform.playerData.onGet = read -> {
            if (read.equals(key)) {
                platform.playerData.onGet = null;
                new net.ofatech.controlcore.application.hud.ForgetHudOnLeave(huds).handle(new PlayerLeft(admin));
            }
        };

        huds.apply(admin.id());

        assertThat(calls).containsExactly("show");
    }

    @Test
    void nothingIsSentAgainWhileItIsStillWaitingButNotForEver() {
        run("cc-set", Map.of("id", "controlcore:hud-context-rules", "value", "compass hide combat"));
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", false));
        platform.scheduler.runAll();
        platform.hudRefuses = true;
        platform.context.put(admin.id(), new PlayerContext.Context("default", "adventure", true));
        platform.scheduler.runAll();
        platform.hudRefuses = false;
        platform.hudLater = true;
        int waiting = platform.hudAnswers.size();

        platform.scheduler.runAll();
        platform.scheduler.runAll();
        platform.scheduler.runAll();

        assertThat(platform.hudAnswers).hasSize(waiting + 1);
        platform.clock.now = platform.clock.now.plus(java.time.Duration.ofSeconds(11));
        platform.scheduler.runAll();
        assertThat(platform.hudAnswers).hasSize(waiting + 2);
    }

    @Test
    void afterLeavingNothingIsKeptSentOrCalledUntilThePlayerIsBack() {
        var huds = ControlCoreApi.get().huds();
        List<String> calls = new java.util.ArrayList<>();
        // Hytale says the player left while it still lists them.
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        int sent = platform.hudShown.size();

        huds.setHidden(admin.id(), true);
        huds.register(net.ofatech.controlcore.domain.model.hud.HudElement.of("minimap", "map")
                .onShow(player -> calls.add("show"))
                .onHide(player -> calls.add("hide")));

        assertThat(platform.hudShown).hasSize(sent);
        assertThat(calls).isEmpty();
        assertThat(huds.isHidden(admin.id())).isFalse();
        platform.players.leave(admin);
        platform.players.join("Admin");
        // As from a mod's own join listener that runs before ControlCore's.
        huds.setHidden(admin.id(), true);
        assertThat(huds.isHidden(admin.id())).isTrue();
    }

    @Test
    void aChangedUpdateGoesOutWhileAnOlderOneIsWaiting() {
        var huds = ControlCoreApi.get().huds();
        platform.hudLater = true;
        huds.setHidden(admin.id(), true);
        int sent = platform.hudShown.size();

        huds.setHidden(admin.id(), false);

        assertThat(platform.hudShown).hasSize(sent + 1);
    }

    @Test
    void aNoticeForAPlayerWhoIsLeavingIsNotKeptOrShown() {
        var notices = ControlCoreApi.get().notifications();
        platform.connectedPublisher.publish(new PlayerLeft(admin));
        var before = java.util.Map.copyOf(platform.overlay.shown);

        notices.toastAll("Restart", "soon", ToastLevel.INFO, 10);
        notices.warningAdmins("disk", "full", ToastLevel.WARNING, 10);

        assertThat(platform.overlay.shown).isEqualTo(before);
        platform.players.leave(admin);
        platform.players.join("Admin");
        notices.warning(admin.id(), "new", "back", ToastLevel.INFO, 10);
        assertThat(platform.overlay.shown.get(admin.id()).warnings())
                .extracting(net.ofatech.controlcore.domain.model.hud.Overlay.Line::text)
                .containsExactly("back");
    }

    @Test
    void aSituationThatCannotBeReadEverySecondIsLoggedOnce() {
        platform.contextClosing.add(admin.id());

        platform.scheduler.runAll();
        platform.scheduler.runAll();
        platform.scheduler.runAll();

        assertThat(platform.log.lines)
                .filteredOn(line -> line.contains("Could not look at the situation"))
                .hasSize(1);
    }

    @Test
    void aPlayerWhoCameBackIsLoggedInFullAgain() {
        platform.contextClosing.add(admin.id());
        platform.scheduler.runAll();
        platform.players.leave(admin);
        platform.scheduler.runAll();
        PlayerInfo again = platform.players.join("Admin");
        assertThat(again.id()).isEqualTo(admin.id());

        platform.scheduler.runAll();

        assertThat(platform.log.lines)
                .filteredOn(line -> line.startsWith("ERROR") && line.contains("Could not look at the situation"))
                .hasSize(2);
    }
}
