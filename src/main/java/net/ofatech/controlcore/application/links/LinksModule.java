package net.ofatech.controlcore.application.links;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.event.SettingChanged;

@AutoService(FeatureModule.class)
public final class LinksModule implements FeatureModule {

    private final LinksService links;

    public LinksModule(LinksService links) {
        this.links = links;
    }

    @Override
    public void setup(ModuleContext context) {
        context.events().subscribe(ServerStarted.class, event -> links.serverStarted());
        context.events().subscribe(SettingChanged.class, event -> links.settingChanged(event.id()));
    }

    @Override
    public void shutdown() {
        links.stopAll();
    }
}
