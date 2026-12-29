package net.ofatech.controlcore.application.hub;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.domain.event.PlayerJoined;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.event.ThemeChosen;

@AutoService(FeatureModule.class)
public final class ThemesModule implements FeatureModule {

    private final ThemeService themes;
    private final HubSessions sessions;
    private final ControlPanelService panel;

    public ThemesModule(ThemeService themes, HubSessions sessions, ControlPanelService panel) {
        this.themes = themes;
        this.sessions = sessions;
        this.panel = panel;
    }

    @Override
    public void setup(ModuleContext context) {
        context.events().subscribe(ServerStarted.class, event -> themes.serverStarted());
        context.events().subscribe(SettingChanged.class, themes::settingChanged);
        context.events()
                .subscribe(
                        PlayerJoined.class,
                        event -> themes.joined(event.player().id()));
        // An open page keeps the look it was drawn with, so it is opened again.
        context.events()
                .subscribe(
                        ThemeChosen.class,
                        event -> sessions.openPage(event.player())
                                .ifPresent(page -> panel.openPage(event.player(), page)));
    }
}
