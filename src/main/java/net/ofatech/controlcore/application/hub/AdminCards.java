package net.ofatech.controlcore.application.hub;

import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.ofatech.controlcore.application.backups.BackupService;
import net.ofatech.controlcore.application.controlpanel.ControlPanelSettings;
import net.ofatech.controlcore.application.diagnostics.DiagnosticsService;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.mods.ModsEditor;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.PlayersService;
import net.ofatech.controlcore.application.restart.RestartService;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HomeCard;
import net.ofatech.controlcore.domain.model.hub.HubButton;
import net.ofatech.controlcore.domain.model.hub.HubElement.Card;
import net.ofatech.controlcore.domain.model.hub.HubReply;
import net.ofatech.controlcore.domain.model.moderation.ReportStatus;
import net.ofatech.controlcore.domain.model.server.BackupFile;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;

/** ControlCore's own cards on Home. */
public final class AdminCards {

    private final ControlPanelSettings panel;
    private final PlayersService players;
    private final BackupService backups;
    private final DiagnosticsService diagnostics;
    private final RestartService restart;
    private final MaintenanceService maintenance;
    private final ServerConfigEditor serverConfig;
    private final ModsEditor mods;
    private final ServerHealth health;
    private final Texts texts;
    private final ModerationService moderation;
    private final Recent<Optional<BackupFile>> newestBackup;
    private final Recent<Long> warnings;

    public AdminCards(
            ControlPanelSettings panel,
            PlayersService players,
            BackupService backups,
            DiagnosticsService diagnostics,
            RestartService restart,
            MaintenanceService maintenance,
            ServerConfigEditor serverConfig,
            ModsEditor mods,
            ServerHealth health,
            Texts texts,
            Clock clock,
            ModerationService moderation) {
        this.newestBackup = new Recent<>(clock, () -> backups.list().stream().findFirst());
        this.warnings = new Recent<>(clock, this::countWarnings);
        this.panel = panel;
        this.players = players;
        this.backups = backups;
        this.diagnostics = diagnostics;
        this.restart = restart;
        this.maintenance = maintenance;
        this.serverConfig = serverConfig;
        this.mods = mods;
        this.health = health;
        this.texts = texts;
        this.moderation = moderation;
    }

    List<HomeCard> all() {
        Predicate<PlayerId> always = who -> true;
        Predicate<PlayerId> seesPlayers = who -> players.maySee(Optional.of(who));
        Predicate<PlayerId> seesHealth = who -> diagnostics.maySee(Optional.of(who));
        return List.of(
                card(
                        "players-online",
                        -500,
                        Text.key("controlcore.hub.home.players", "Players online"),
                        seesPlayers,
                        tr -> tr.t(
                                "controlcore.hub.home.players_count",
                                "online",
                                health.playersOnline(),
                                "max",
                                health.maxPlayers()),
                        ControlPanelTab.PLAYERS,
                        always),
                card(
                        "last-backup",
                        -400,
                        Text.key("controlcore.hub.home.backup", "Last backup"),
                        who -> backups.mayManage(Optional.of(who)),
                        this::lastBackup,
                        ControlPanelTab.SERVER_CONFIGS,
                        always),
                card(
                        "server-health",
                        -300,
                        Text.key("controlcore.hub.home.health", "Server health"),
                        seesHealth,
                        this::warnings,
                        ControlPanelTab.HEALTH,
                        always),
                card(
                        "pending-restarts",
                        -200,
                        Text.key("controlcore.hub.home.restart", "Restart"),
                        who -> restart.mayManage(Optional.of(who)),
                        this::pendingRestarts,
                        ControlPanelTab.HEALTH,
                        seesHealth),
                card(
                        "maintenance-mode",
                        -100,
                        Text.key("controlcore.hub.home.maintenance", "Maintenance"),
                        who -> maintenance.mayManage(Optional.of(who)),
                        tr -> maintenance.status(Optional.empty(), tr), // Seen by managers only.
                        ControlPanelTab.PLAYERS,
                        seesPlayers),
                reportsCard());
    }

    private HomeCard reportsCard() {
        return HomeCard.of("controlcore:reports-waiting", who -> {
                    Card card = Card.of(
                            "reports-waiting",
                            Text.key("controlcore.home.reports", "Open reports"),
                            Text.of(texts.forPlayer(Optional.of(who))
                                    .t("controlcore.home.reports_count", "count", openReports(who))));
                    return card.withButton(HubButton.of("open", Text.key("controlcore.ui.hub.open", "Open")));
                })
                .withOrder(0)
                .onlyFor(who -> panel.panelEnabled() && openReports(who) > 0)
                .onClick(click -> HubReply.none().opening("controlcore:reports"));
    }

    private int openReports(PlayerId viewer) {
        var found = moderation.actingFor(viewer).staffReports();
        if (!found.isSuccess()) {
            return 0;
        }
        return (int) found.value().stream()
                .filter(report -> report.status() == ReportStatus.OPEN)
                .count();
    }

    /** @param mayOpen who gets the button to the page, for a card whose page needs another right than the card */
    private HomeCard card(
            String key,
            int order,
            Text title,
            Predicate<PlayerId> maySee,
            Function<Translator, String> body,
            ControlPanelTab page,
            Predicate<PlayerId> mayOpen) {
        return HomeCard.of("controlcore:" + key, who -> {
                    Card card = Card.of(key, title, Text.of(body.apply(texts.forPlayer(Optional.of(who)))));
                    return mayOpen.test(who)
                            ? card.withButton(HubButton.of("open", Text.key("controlcore.ui.hub.open", "Open")))
                            : card;
                })
                .withOrder(order)
                .onlyFor(who -> panel.panelEnabled() && maySee.test(who))
                .onClick(click -> HubReply.none().opening(HubMenu.id(page)));
    }

    private String lastBackup(Translator tr) {
        if (!backups.configured() || backups.running() || backups.preparingRestore()) {
            return backups.status(tr);
        }
        return newestBackup
                .get()
                .map(file -> backups.describe(file, tr))
                .orElseGet(() -> tr.t("controlcore.hub.home.no_backup"));
    }

    private String warnings(Translator tr) {
        long count = warnings.get();
        return count == 0
                ? tr.t("controlcore.hub.home.healthy")
                : tr.t("controlcore.hub.home.warnings", "count", count);
    }

    private long countWarnings() {
        return diagnostics.sections(texts.forPlayer(Optional.empty())).stream()
                .flatMap(section -> section.lines().stream())
                .filter(line -> line.warning())
                .count();
    }

    private String pendingRestarts(Translator tr) {
        int waiting =
                serverConfig.pendingRestart().size() + mods.pendingRestart().size();
        String line = waiting == 0
                ? tr.t("controlcore.hub.home.no_restart")
                : tr.t("controlcore.hub.home.restart_needed", "count", waiting);
        return restart.counting() ? restart.status(tr) + " " + line : line;
    }
}
