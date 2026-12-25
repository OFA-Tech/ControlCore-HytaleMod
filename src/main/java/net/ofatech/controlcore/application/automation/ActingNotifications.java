package net.ofatech.controlcore.application.automation;

import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;

/** Notices with one player's rights: only admins send them. */
record ActingNotifications(NotificationService notices, Acting who) implements NotificationsApi {

    @Override
    public NotificationsApi actingFor(PlayerId player) {
        return notices.actingFor(player);
    }

    @Override
    public void message(PlayerId player, String text) {
        if (who.admin()) {
            notices.message(player, text);
        }
    }

    @Override
    public void message(PlayerId player, String text, String color) {
        if (who.admin()) {
            notices.message(player, text, color);
        }
    }

    @Override
    public void broadcast(String text) {
        if (who.admin()) {
            notices.broadcast(text);
        }
    }

    @Override
    public void toAdmins(String text) {
        if (who.admin()) {
            notices.toAdmins(text);
        }
    }

    @Override
    public void title(PlayerId player, String title, String subtitle) {
        if (who.admin()) {
            notices.title(player, title, subtitle);
        }
    }

    @Override
    public void titleAll(String title, String subtitle) {
        if (who.admin()) {
            notices.titleAll(title, subtitle);
        }
    }

    @Override
    public void toast(PlayerId player, String title, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.toast(player, title, text, level, seconds);
        }
    }

    @Override
    public void toastAll(String title, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.toastAll(title, text, level, seconds);
        }
    }

    @Override
    public void warning(PlayerId player, String id, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.warning(player, id, text, level, seconds);
        }
    }

    @Override
    public void warningAll(String id, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.warningAll(id, text, level, seconds);
        }
    }

    @Override
    public void clearWarning(PlayerId player, String id) {
        if (who.admin()) {
            notices.clearWarning(player, id);
        }
    }

    @Override
    public void clearWarningAll(String id) {
        if (who.admin()) {
            notices.clearWarningAll(id);
        }
    }

    @Override
    public void toastAdmins(String title, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.toastAdmins(title, text, level, seconds);
        }
    }

    @Override
    public void warningAdmins(String id, String text, ToastLevel level, int seconds) {
        if (who.admin()) {
            notices.warningAdmins(id, text, level, seconds);
        }
    }

    @Override
    public void clearWarningAdmins(String id) {
        if (who.admin()) {
            notices.clearWarningAdmins(id);
        }
    }
}
