package net.ofatech.controlcore.fakes;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.List;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;

/** Two modules that stay off unless a test asks for them. The second is shut down first and fails there. */
public final class TestModules {

    public static Error failure;
    public static final List<String> SHUT_DOWN = new ArrayList<>();

    private TestModules() {}

    @AutoService(FeatureModule.class)
    public static final class First implements FeatureModule {

        @Override
        public boolean isEnabled(ModuleContext context) {
            return failure != null;
        }

        @Override
        public void shutdown() {
            SHUT_DOWN.add("first");
        }
    }

    @AutoService(FeatureModule.class)
    public static final class Second implements FeatureModule {

        @Override
        public boolean isEnabled(ModuleContext context) {
            return failure != null;
        }

        @Override
        public void shutdown() {
            throw failure;
        }
    }
}
