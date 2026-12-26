package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import java.util.Optional;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.players.ModerationService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.players.PlayerRights;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.HubPage;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;

/** Registers the staff Reports page for players with the Reports right. */
@AutoService(FeatureModule.class)
public final class ReportsModule implements FeatureModule {

    private final HubPages pages;
    private final ModerationService moderation;
    private final PlayerDirectory directory;
    private final PlayerRights rights;
    private final ControlPanelService panel;
    private final Texts texts;
    private final Log log;

    public ReportsModule(
            HubPages pages,
            ModerationService moderation,
            PlayerDirectory directory,
            PlayerRights rights,
            ControlPanelService panel,
            Texts texts,
            Log log) {
        this.pages = pages;
        this.moderation = moderation;
        this.directory = directory;
        this.rights = rights;
        this.panel = panel;
        this.texts = texts;
        this.log = log;
    }

    @Override
    public void setup(ModuleContext context) {
        HubPage page = HubPage.of(
                        "controlcore:reports",
                        Text.key("controlcore.moderation.reports", "Reports"),
                        player -> forViewer(player).read())
                .onlyFor(who -> rights.mayReport(Optional.of(who)))
                .onClick(click -> forViewer(click.player()).onClick().apply(click));
        pages.register("controlcore", 0, page);
        log.info("Registered the staff Reports page");
    }

    private ReportsPage forViewer(PlayerId player) {
        return new ReportsPage(
                moderation.actingFor(player),
                directory,
                texts.forPlayer(Optional.of(player)),
                () -> panel.maySee(player, ControlPanelTab.PLAYERS));
    }
}
