package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.api.NotificationsApi;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.ReportFiled;
import net.ofatech.controlcore.domain.model.hud.ToastLevel;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Players;

/** Tells staff who hold the Reports right about a newly filed report, using the existing admin toast. */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class ReportFiledNotifier implements ModEventHandler<ReportFiled> {

    private final Players players;
    private final PlayerRights rights;
    private final NotificationsApi notifications;
    private final Texts texts;

    public ReportFiledNotifier(Players players, PlayerRights rights, NotificationsApi notifications, Texts texts) {
        this.players = players;
        this.rights = rights;
        this.notifications = notifications;
        this.texts = texts;
    }

    @Override
    public Class<ReportFiled> eventType() {
        return ReportFiled.class;
    }

    @Override
    public void handle(ReportFiled event) {
        players.online().stream()
                .filter(info -> !info.id().equals(event.reported()))
                .filter(info -> rights.mayReport(Optional.of(info.id())))
                .forEach(info -> {
                    Translator tr = texts.forPlayer(Optional.of(info.id()));
                    notifications.toast(
                            info.id(),
                            tr.t("controlcore.moderation.reports"),
                            tr.t("controlcore.moderation.new_report"),
                            ToastLevel.WARNING,
                            10);
                });
    }
}
