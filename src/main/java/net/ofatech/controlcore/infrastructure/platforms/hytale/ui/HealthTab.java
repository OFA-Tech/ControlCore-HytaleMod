package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.Value;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.util.List;
import net.ofatech.controlcore.application.hub.ConfirmGate;
import net.ofatech.controlcore.application.slowdown.SlowdownService;
import net.ofatech.controlcore.domain.model.diagnostics.DiagnosticsView;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

final class HealthTab {

    static final int MAX_VALUE = 150;

    private static final String REFRESH = "HealthRefresh";
    private static final String REPORT = "HealthReport";
    private static final String DELETE_COPY = "HealthDeleteCopy";
    private static final String ACT = "HealthAct";
    private static final long CONFIRM_MILLIS = 10_000;
    private static final String LIST = "#HealthList";
    private static final String ROW = "HealthRow.ui";
    private static final String HEADING = "SettingCategory.ui";
    private static final String ICONS = "Pages/ControlCore/Icons/";

    interface Host {
        void rebuild();

        void send(UICommandBuilder update);
    }

    private final Look look;
    private final DiagnosticsView view;
    private final Translator tr;
    private final Host host;
    private final ConfirmGate confirm = new ConfirmGate(CONFIRM_MILLIS);

    HealthTab(Look look, DiagnosticsView view, Translator tr, Host host) {
        this.look = look;
        this.view = view;
        this.tr = tr;
        this.host = host;
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        commands.set("#HealthPauseMinutes.PlaceholderText", tr.t("controlcore.panel.health.pause_hint"));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HealthRefresh", EventData.of(PanelAction.KEY, REFRESH));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HealthReport", EventData.of(PanelAction.KEY, REPORT));
        int index = 0;
        for (DiagnosticsView.Section section : view.sections()) {
            String heading = LIST + "[" + index++ + "]";
            commands.append(LIST, look.layout(HEADING));
            commands.set(heading + " #Text.Text", section.title());
            long warnings = section.lines().stream()
                    .filter(DiagnosticsView.Line::warning)
                    .count();
            commands.set(
                    heading + " #Count.Text",
                    warnings == 0 ? "" : tr.t("controlcore.panel.health.warnings", "count", warnings));
            for (DiagnosticsView.Line line : section.lines()) {
                String row = LIST + "[" + index++ + "]";
                commands.append(LIST, look.layout(ROW));
                commands.set(row + " #Label.Text", line.label());
                commands.set(row + " #Value.Text", shorten(line.value()));
                commands.set(row + " #State.Background", ICONS + (line.warning() ? "Error.png" : "Saved.png"));
                if (line.warning()) {
                    commands.set(row + " #Value.Style", Value.ref(look.kit(), "HealthWarnStyle"));
                }
                if (!line.action().isEmpty()) {
                    commands.set(row + " #Delete.Visible", true);
                    commands.set(row + " #Delete.Text", line.button());
                    events.addEventBinding(
                            CustomUIEventBindingType.Activating,
                            row + " #Delete",
                            new EventData()
                                    .append(PanelAction.KEY, ACT)
                                    .append(PanelAction.ID, line.action())
                                    .append("@SlowdownMinutes", "#HealthPauseMinutes.Value"));
                }
                if (!line.copyId().isEmpty()) {
                    commands.set(row + " #Delete.Visible", true);
                    events.addEventBinding(
                            CustomUIEventBindingType.Activating,
                            row + " #Delete",
                            new EventData().append(PanelAction.KEY, DELETE_COPY).append(PanelAction.ID, line.copyId()));
                }
            }
        }
    }

    boolean handle(PanelAction action) {
        switch (action.name()) {
            case REFRESH -> {
                host.rebuild();
                footer(Result.success(tr.t("controlcore.panel.health.refreshed")));
            }
            case REPORT -> footer(view.writeReport());
            case DELETE_COPY -> deleteCopy(action.id);
            case ACT -> {
                String minutes = action.form("SlowdownMinutes").strip();
                act(
                        action.id.equals(SlowdownService.PAUSE) && !minutes.isEmpty()
                                ? action.id + ":" + minutes
                                : action.id);
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    private void act(String action) {
        // Restoring takes a second press.
        if (action.equals(SlowdownService.RESTORE) && !confirm.confirmed(action)) {
            footer(Result.success(tr.t("controlcore.panel.health.confirm_restore")));
            return;
        }
        Result<String> done = view.act(action);
        host.rebuild();
        footer(done);
    }

    private void deleteCopy(String id) {
        if (!confirm.confirmed(id)) {
            footer(Result.success(tr.t("controlcore.panel.health.confirm_delete_copy")));
            return;
        }
        Result<String> deleted = view.deleteCopy(id);
        host.rebuild();
        footer(deleted);
    }

    private void footer(Result<String> result) {
        UICommandBuilder update = new UICommandBuilder();
        update.set("#FooterStatus.Text", result.isSuccess() ? result.value() : tr.error(result.error()));
        host.send(update);
    }

    private static String shorten(String value) {
        String single = String.join(" ", List.of(value.split("\\R")));
        return single.length() <= MAX_VALUE ? single : single.substring(0, MAX_VALUE - 1) + "…";
    }
}
