package net.ofatech.controlcore.application.slowdown;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;

@AutoService(FeatureModule.class)
public final class SlowdownModule implements FeatureModule {

    private final SlowdownService slowdown;
    private final ServerConfigEditor serverConfig;

    public SlowdownModule(SlowdownService slowdown, ServerConfigEditor serverConfig) {
        this.slowdown = slowdown;
        this.serverConfig = serverConfig;
    }

    @Override
    public String name() {
        return "slowdown";
    }

    @Override
    public void start(ModuleContext context) {
        serverConfig.onWrite(slowdown::changedByAdmin);
        serverConfig.note(ServerConfigEditor.idOf("MaxViewRadius"), slowdown::viewNote);
        slowdown.recover();
    }

    @Override
    public void shutdown() {
        slowdown.stop();
    }
}
