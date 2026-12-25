package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.Optional;
import net.ofatech.controlcore.application.hub.ConfirmGate;
import net.ofatech.controlcore.domain.model.server.MaintenanceView;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;

/** The maintenance bar of the Health tab, for whoever holds the maintenance right but not the Players tab. */
final class HealthMaintenance {

    static final String TOGGLE = "HealthMaintenance";

    private static final long CONFIRM_MILLIS = 10_000;
    private static final int ROW = 40;

    interface Host {
        void send(UICommandBuilder update);

        void resize(String element, int pixels, UICommandBuilder update);
    }

    private final Optional<MaintenanceView> view;
    private final Translator tr;
    private final Host host;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);

    HealthMaintenance(Optional<MaintenanceView> view, Translator tr, Host host) {
        this.view = view;
        this.tr = tr;
        this.host = host;
    }

    void build(UICommandBuilder commands, UIEventBuilder events, boolean health, boolean restartRowShown) {
        commands.set("#HealthMaintRow.Visible", view.isPresent() && health);
        if (view.isEmpty() || !health) {
            return;
        }
        MaintenanceView shown = view.get();
        commands.set("#HealthMaintMessage.Value", shown.message());
        commands.set("#HealthMaintMotd.Value", shown.motd());
        commands.set("#HealthMaintMessage.PlaceholderText", tr.t("controlcore.panel.maintenance.message_hint"));
        commands.set("#HealthMaintMotd.PlaceholderText", tr.t("controlcore.panel.maintenance.motd_hint"));
        commands.set("#HealthMaintOffAfter.PlaceholderText", tr.t("controlcore.panel.maintenance.off_after_hint"));
        events.addEventBinding(
                CustomUIEventBindingType.Activating,
                "#HealthMaintToggle",
                new EventData()
                        .append(PanelAction.KEY, TOGGLE)
                        .append("@MaintenanceMessage", "#HealthMaintMessage.Value")
                        .append("@MaintenanceMotd", "#HealthMaintMotd.Value")
                        .append("@MaintenanceOffAfter", "#HealthMaintOffAfter.Value"));
        host.resize(
                "#HealthList",
                RestartControls.HEALTH_LIST - (restartRowShown ? RestartControls.HEALTH_ROW : 0) - ROW,
                commands);
        show(commands);
    }

    private void show(UICommandBuilder commands) {
        commands.set("#HealthMaintText.Text", view.get().status());
        commands.set(
                "#HealthMaintToggle.Text",
                tr.t(
                        view.get().on()
                                ? "controlcore.panel.maintenance.turn_off"
                                : "controlcore.panel.maintenance.turn_on"));
    }

    boolean handle(PanelAction action) {
        if (!TOGGLE.equals(action.name())) {
            return false;
        }
        if (view.isEmpty()) {
            host.send(new UICommandBuilder());
            return true;
        }
        MaintenanceView shown = view.get();
        if (shown.on()) {
            confirm.disarm();
            done(shown.turnOff());
        } else if (confirm.confirmed(TOGGLE)) {
            done(shown.turnOn(
                    action.form("MaintenanceMessage"),
                    action.form("MaintenanceMotd"),
                    action.form("MaintenanceOffAfter")));
        } else {
            UICommandBuilder update = new UICommandBuilder();
            update.set("#FooterStatus.Text", tr.t("controlcore.panel.maintenance.confirm_on"));
            host.send(update);
        }
        return true;
    }

    private void done(Result<String> result) {
        UICommandBuilder update = new UICommandBuilder();
        show(update);
        update.set("#FooterStatus.Text", result.isSuccess() ? result.value() : tr.error(result.error()));
        host.send(update);
    }
}
