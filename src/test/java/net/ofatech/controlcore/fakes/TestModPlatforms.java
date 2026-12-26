package net.ofatech.controlcore.fakes;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.platform.CapabilityBinder;
import net.ofatech.controlcore.domain.ports.platform.ModPlatform;
import net.ofatech.controlcore.domain.result.Result;

public final class TestModPlatforms {

    public static final String WORKING = "Test:Greeter";
    public static final String BROKEN = "Test:Broken";

    public static final List<PlayerId> OPENED = new CopyOnWriteArrayList<>();

    public interface Greeter {
        Result<Void> greet(PlayerId player);
    }

    public static Error brokenWith = new NoClassDefFoundError("at/example/MissingApi");

    public static Error brokenAtCreation;

    public static Error releaseFails;
    public static Error workingReleaseFails;

    public static final List<String> RELEASED = new CopyOnWriteArrayList<>();

    private TestModPlatforms() {}

    @AutoService(ModPlatform.class)
    public static final class Working implements ModPlatform {

        @Override
        public String modId() {
            return WORKING;
        }

        @Override
        public void bind(CapabilityBinder binder) {
            binder.onRelease(() -> {
                RELEASED.add("working");
                if (workingReleaseFails != null) {
                    throw workingReleaseFails;
                }
            });
            binder.provide(Greeter.class, () -> player -> {
                OPENED.add(player);
                return Result.success();
            });
        }
    }

    public interface Shared {
        String owner();
    }

    public static final String EARLY = "Test:Zulu";
    public static final String LATE = "Test:Alpha";

    /** Its class name comes first and its mod id last, the other way round from {@link Late}. */
    @AutoService(ModPlatform.class)
    public static final class Early implements ModPlatform {

        @Override
        public String modId() {
            return EARLY;
        }

        @Override
        public void bind(CapabilityBinder binder) {
            binder.provide(Shared.class, () -> () -> EARLY);
        }
    }

    @AutoService(ModPlatform.class)
    public static final class Late implements ModPlatform {

        @Override
        public String modId() {
            return LATE;
        }

        @Override
        public void bind(CapabilityBinder binder) {
            binder.provide(Shared.class, () -> () -> LATE);
        }
    }

    @AutoService(ModPlatform.class)
    public static final class Broken implements ModPlatform {

        public Broken() {
            if (brokenAtCreation != null) {
                throw brokenAtCreation;
            }
        }

        @Override
        public String modId() {
            return BROKEN;
        }

        @Override
        public void bind(CapabilityBinder binder) {
            if (releaseFails != null) {
                binder.onRelease(() -> RELEASED.add("broken"));
                binder.onRelease(() -> {
                    throw releaseFails;
                });
            }
            throw brokenWith;
        }
    }
}
