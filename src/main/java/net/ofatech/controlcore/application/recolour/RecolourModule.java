package net.ofatech.controlcore.application.recolour;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;

@AutoService(FeatureModule.class)
public final class RecolourModule implements FeatureModule {

    private final RecolourService recolour;

    public RecolourModule(RecolourService recolour) {
        this.recolour = recolour;
    }

    // Every mod is set up and no player has joined: a mod that depends on ControlCore starts after it.
    @Override
    public void start(ModuleContext context) {
        recolour.paint();
    }
}
