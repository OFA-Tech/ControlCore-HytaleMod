package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;

@AutoService(FeatureModule.class)
public final class AutomationModule implements FeatureModule {

    private final AutomationService automation;

    public AutomationModule(AutomationService automation) {
        this.automation = automation;
    }

    @Override
    public void shutdown() {
        automation.stop();
    }
}
