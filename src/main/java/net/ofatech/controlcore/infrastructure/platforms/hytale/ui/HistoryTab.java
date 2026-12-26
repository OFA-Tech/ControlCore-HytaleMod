package net.ofatech.controlcore.infrastructure.platforms.hytale.ui;

import com.hypixel.hytale.protocol.packets.interface_.CustomUIEventBindingType;
import com.hypixel.hytale.server.core.ui.DropdownEntryInfo;
import com.hypixel.hytale.server.core.ui.LocalizableString;
import com.hypixel.hytale.server.core.ui.builder.EventData;
import com.hypixel.hytale.server.core.ui.builder.UICommandBuilder;
import com.hypixel.hytale.server.core.ui.builder.UIEventBuilder;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.application.history.ClearHistoryCommand;
import net.ofatech.controlcore.application.history.HistoryCommand;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.model.history.HistoryView.Filter;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;
import net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks.Look;

final class HistoryTab {

    static final int ROWS = 200;

    private static final String SEARCH = "HistorySearch";
    private static final String ROLLBACK = "HistoryRollback";
    private static final String CLEAR = "HistoryClear";
    private static final String OLDER = "HistoryOlder";
    private static final String ROW = "HistoryRow.ui";
    private static final String LIST = "#HistoryList";
    private static final String ICONS = "Pages/ControlCore/Icons/";

    interface Host {
        void rebuild();

        void send(UICommandBuilder update);

        void showRestartNotice(UICommandBuilder update);

        /** Runs on the player's world thread while the panel is open; otherwise tells the player the text. */
        void whileOpenOrTell(Runnable work, String closedText);
    }

    private final Look look;
    private final HistoryView view;
    private final Translator tr;
    private final Host host;
    private final Log log;
    private List<HistoryView.Entry> entries = List.of();
    private int total;
    private long newest;
    private String query = "";
    private Filter filter = Filter.ALL;
    private Set<String> targets;
    private int rows = ROWS;
    private String clearAge = "90";
    private String armedClear;

    HistoryTab(Look look, HistoryView view, Translator tr, Host host, Log log) {
        this.log = log;
        this.look = look;
        this.view = view;
        this.tr = tr;
        this.host = host;
    }

    void build(UICommandBuilder commands, UIEventBuilder events) {
        targets = null;
        entries = view.entries(rows);
        total = Math.max(entries.size(), view.total());
        commands.set("#HistoryOlder.Visible", total > entries.size());
        commands.set(
                "#HistoryOlder.Text",
                tr.t("controlcore.panel.history.older", "count", Math.min(ROWS, total - entries.size())));
        events.addEventBinding(
                CustomUIEventBindingType.Activating, "#HistoryOlder", EventData.of(PanelAction.KEY, OLDER));
        newest = view.newest();
        commands.set(
                "#HistoryFilter.Entries",
                Arrays.stream(Filter.values())
                        .map(option -> new DropdownEntryInfo(
                                LocalizableString.fromString(tr.t("controlcore.panel.history.filter."
                                        + option.name().toLowerCase(Locale.ROOT))),
                                option.name()))
                        .toList());
        commands.set("#HistoryFilter.Value", filter.name());
        commands.set("#HistorySearch.Value", query);
        commands.set("#HistorySearch.PlaceholderText", tr.t("controlcore.panel.history.search_hint"));
        EventData search = new EventData()
                .append(PanelAction.KEY, SEARCH)
                .append(PanelAction.VALUE, "#HistorySearch.Value")
                .append(PanelAction.FILTER, "#HistoryFilter.Value");
        events.addEventBinding(CustomUIEventBindingType.ValueChanged, "#HistorySearch", search);
        events.addEventBinding(CustomUIEventBindingType.ValueChanged, "#HistoryFilter", search);
        commands.set("#HistoryClearAge.Visible", view.canClear());
        commands.set("#HistoryClear.Visible", view.canClear());
        if (view.canClear()) {
            commands.set("#HistoryClearAge.PlaceholderText", tr.t("controlcore.panel.history.clear_hint"));
            commands.set("#HistoryClearAge.Value", clearAge);
            events.addEventBinding(
                    CustomUIEventBindingType.Activating,
                    "#HistoryClear",
                    new EventData().append(PanelAction.KEY, CLEAR).append(PanelAction.VALUE, "#HistoryClearAge.Value"));
        }
        commands.set("#HistoryEmpty.Visible", entries.isEmpty());
        for (int index = 0; index < entries.size(); index++) {
            HistoryView.Entry entry = entries.get(index);
            String row = LIST + "[" + index + "]";
            commands.append(LIST, look.layout(ROW));
            commands.set(row + " #State.Background", ICONS + icon(entry));
            commands.set(row + " #What.Text", entry.what());
            commands.set(
                    row + " #Change.Text",
                    tr.t("controlcore.panel.history.change", "before", entry.before(), "after", entry.after()));
            commands.set(row + " #Details.Text", details(entry));
            commands.set(
                    row + " #RolledBack.Visible",
                    entry.rolledBack() || !entry.noUndoWhy().isEmpty());
            commands.set(
                    row + " #RolledBack.Text",
                    entry.rolledBack() ? tr.t("controlcore.panel.history.rolled_back") : entry.noUndoWhy());
            commands.set(row + " #Rollback.Visible", entry.canRollback());
            if (entry.canRollback()) {
                events.addEventBinding(
                        CustomUIEventBindingType.Activating,
                        row + " #Rollback",
                        new EventData()
                                .append(PanelAction.KEY, ROLLBACK)
                                .append(PanelAction.ID, Long.toString(entry.id())));
            }
        }
        applySearch(commands);
    }

    boolean has(String target) {
        if (targets == null) {
            targets = view.targets();
        }
        return targets.contains(target) || targets.contains("setting:" + target);
    }

    void focus(String target, UICommandBuilder update) {
        query = target;
        filter = Filter.ALL;
        update.set("#HistorySearch.Value", query);
        update.set("#HistoryFilter.Value", filter.name());
        applySearch(update);
    }

    boolean stale() {
        return view.newest() != newest;
    }

    boolean handle(PanelAction action) {
        switch (action.name()) {
            case SEARCH -> {
                query = action.value == null ? "" : action.value;
                filter = Filter.of(action.filter);
                UICommandBuilder update = new UICommandBuilder();
                applySearch(update);
                host.send(update);
            }
            case OLDER -> {
                rows += ROWS;
                host.rebuild();
            }
            case ROLLBACK -> rollback(action.id);
            case CLEAR -> clear(action.value);
            default -> {
                return false;
            }
        }
        return true;
    }

    private void clear(String age) {
        String chosen = age == null || age.isBlank() ? clearAge : age.strip().toLowerCase(Locale.ROOT);
        UICommandBuilder update = new UICommandBuilder();
        Result<Optional<Duration>> parsed = ClearHistoryCommand.age(chosen);
        if (parsed.isFailure()) {
            armedClear = null;
            update.set("#FooterStatus.Text", tr.error(parsed.error()));
            host.send(update);
            return;
        }
        if (!chosen.equals(armedClear)) {
            armedClear = chosen;
            clearAge = chosen;
            update.set(
                    "#FooterStatus.Text",
                    tr.t(
                            "controlcore.panel.history.confirm_clear",
                            "what",
                            parsed.value().isEmpty()
                                    ? tr.t("controlcore.panel.history.clear_age.all")
                                    : tr.t(
                                            "controlcore.panel.history.clear_age.days",
                                            "days",
                                            parsed.value().get().toDays())));
            update.set("#HistoryClear.Text", tr.t("controlcore.panel.confirm"));
            host.send(update);
            return;
        }
        armedClear = null;
        Result<String> result = view.clear(parsed.value());
        if (result.isSuccess()) {
            host.rebuild();
        }
        update.set("#FooterStatus.Text", result.isSuccess() ? result.value() : tr.error(result.error()));
        host.send(update);
    }

    private void rollback(String id) {
        long number;
        try {
            number = Long.parseLong(id);
        } catch (NumberFormatException e) {
            return;
        }
        CompletableFuture<Result<String>> later;
        try {
            // Never waits: a spawn or weather undo needs a world's thread, and this runs on one.
            later = view.rollbackLater(number);
        } catch (RuntimeException e) {
            later = CompletableFuture.failedFuture(e);
        }
        later.whenComplete((answer, failure) -> {
            Result<String> result = answer;
            if (failure != null) {
                log.error(
                        "The undo of change #" + number + " from the History tab failed",
                        Failures.withoutText(failure));
                Failures.throwIfFatal(failure);
                result = Result.failure(Error.failure(
                        "History.UndoError",
                        Text.key(
                                "controlcore.errors.history.undo_error",
                                "The undo failed. The server log has the details.")));
            }
            Result<String> shown = result;
            host.whileOpenOrTell(() -> showRollback(shown), text(shown));
        });
    }

    private String text(Result<String> result) {
        return result.isSuccess() ? result.value() : tr.error(result.error());
    }

    private void showRollback(Result<String> result) {
        if (result.isSuccess()) {
            host.rebuild();
        }
        UICommandBuilder update = new UICommandBuilder();
        update.set("#FooterStatus.Text", text(result));
        host.showRestartNotice(update);
        host.send(update);
    }

    private void applySearch(UICommandBuilder commands) {
        String wanted = query.strip().toLowerCase(Locale.ROOT);
        int shown = 0;
        for (int index = 0; index < entries.size(); index++) {
            HistoryView.Entry entry = entries.get(index);
            boolean visible = filter.accepts(entry) && HistoryCommand.matches(entry, wanted);
            commands.set(LIST + "[" + index + "].Visible", visible);
            if (visible) {
                shown++;
            }
        }
        commands.set(
                "#HistoryStatus.Text",
                total > entries.size()
                        ? tr.t(
                                "controlcore.panel.history.shown_newest",
                                "shown",
                                shown,
                                "newest",
                                entries.size(),
                                "total",
                                total)
                        : tr.t("controlcore.panel.history.shown", "shown", shown, "total", total));
    }

    private String details(HistoryView.Entry entry) {
        String text = tr.t(
                "controlcore.panel.history.details",
                "id",
                entry.id(),
                "when",
                entry.when(),
                "who",
                entry.who(),
                "source",
                entry.source());
        return entry.restart() ? text + " · " + tr.t("controlcore.panel.history.restart") : text;
    }

    private static String icon(HistoryView.Entry entry) {
        if (entry.rollback() || entry.rolledBack()) {
            return "Undo.png";
        }
        return entry.restart() ? "Restart.png" : "Changed.png";
    }
}
