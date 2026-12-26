package net.ofatech.controlcore.application.runtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.players.PlayerRights;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.ReportFiled;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Staff who hold the Reports right are toasted when a report is filed. */
class ModerationReportsToastTest extends RuntimeTestBase {

    private PlayerInfo admin;
    private PlayerInfo staff;
    private PlayerInfo guest;
    private PlayerInfo victim;
    private Texts texts;
    private List<String> toasts;

    @BeforeEach
    void start() {
        runtime.setup();
        runtime.start();
        admin = platform.players.join("Admin");
        staff = platform.players.join("Staff");
        guest = platform.players.join("Guest");
        victim = platform.players.join("Victim");
        platform.deniedNodesFor.put(staff.id(), java.util.List.of("admin", "settings"));
        platform.deniedNodesFor.put(guest.id(), java.util.List.of("admin", "settings", "players.reports"));
        platform.deniedNodesFor.put(victim.id(), java.util.List.of("admin", "settings", "players.reports"));
        texts = service(Texts.class);
        toasts = new ArrayList<>();
    }

    @Test
    void staffWithTheReportsRightAreToastedWhenAReportIsFiled() {
        NotificationsApi fake = recordingNotifications();
        var notifier = new net.ofatech.controlcore.application.players.ReportFiledNotifier(
                platform.players, service(PlayerRights.class), fake, texts);
        notifier.handle(new ReportFiled("r-1", victim.id()));
        assertThat(toasts).anyMatch(t -> t.contains(staff.id().toString()));
        assertThat(toasts).noneMatch(t -> t.contains(guest.id().toString()));
        assertThat(toasts).noneMatch(t -> t.contains(victim.id().toString()));
    }

    @Test
    void theReportedPlayerIsNeverToasted() {
        platform.deniedNodesFor.put(victim.id(), List.of("admin", "settings"));
        NotificationsApi fake = recordingNotifications();
        var notifier = new net.ofatech.controlcore.application.players.ReportFiledNotifier(
                platform.players, service(PlayerRights.class), fake, texts);
        notifier.handle(new ReportFiled("r-1", victim.id()));
        assertThat(toasts).noneMatch(t -> t.contains(victim.id().toString()));
    }

    private NotificationsApi recordingNotifications() {
        return new NotificationsApi() {
            public NotificationsApi actingFor(PlayerId player) {
                return this;
            }

            public void message(PlayerId player, String text) {}

            public void message(PlayerId player, String text, String color) {}

            public void broadcast(String text) {}

            public void toAdmins(String text) {}

            public void title(PlayerId player, String title, String subtitle) {}

            public void titleAll(String title, String subtitle) {}

            public void toast(PlayerId player, String title, String text, ToastLevel level, int seconds) {
                toasts.add(player + ":" + title);
            }

            public void toastAll(String title, String text, ToastLevel level, int seconds) {}

            public void warning(PlayerId player, String id, String text, ToastLevel level, int seconds) {}

            public void warningAll(String id, String text, ToastLevel level, int seconds) {}

            public void clearWarning(PlayerId player, String id) {}

            public void clearWarningAll(String id) {}

            public void toastAdmins(String title, String text, ToastLevel level, int seconds) {}

            public void warningAdmins(String id, String text, ToastLevel level, int seconds) {}

            public void clearWarningAdmins(String id) {}
        };
    }
}
