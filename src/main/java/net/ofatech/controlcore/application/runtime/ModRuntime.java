package net.ofatech.controlcore.application.runtime;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.ControlCoreApiProvider;
import net.ofatech.controlcore.api.ControlCoreEvents;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModCommand;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.component.ModTask;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.component.TaskSchedule;
import net.ofatech.controlcore.application.event.DomainEventBus;
import net.ofatech.controlcore.application.event.ModEvents;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.keymaps.KeyDetectionService;
import net.ofatech.controlcore.application.text.CommandTexts;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.DomainEvent;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.command.CommandRegistrar;
import net.ofatech.controlcore.domain.ports.config.SettingsProvider;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.KeyDetection;
import net.ofatech.controlcore.domain.ports.game.KeyDetections;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.game.Scheduler.ScheduledTask;
import net.ofatech.controlcore.domain.ports.mods.ModLookup;
import net.ofatech.controlcore.domain.ports.platform.Capabilities;
import net.ofatech.controlcore.domain.ports.platform.CapabilityBinder;
import net.ofatech.controlcore.domain.ports.platform.ModPlatform;
import net.ofatech.controlcore.domain.ports.platform.Platform;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class ModRuntime {

    private final Platform platform;
    private final ComponentIndex index;
    private final Injector injector;
    private final CapabilityRegistry capabilities = new CapabilityRegistry();
    private final List<Subscription> subscriptions = new ArrayList<>();
    private final List<FeatureModule> modules = new ArrayList<>();
    private final List<ScheduledTask> scheduled = new ArrayList<>();
    private final List<ModTask> shutdownTasks = new ArrayList<>();
    private final List<Runnable> releaseActions = new ArrayList<>();

    private Log log;
    private DomainEventBus bus;
    private ModuleContext context;
    private ControlCoreApi api;

    public ModRuntime(Platform platform, ClassLoader classLoader) {
        this.platform = platform;
        this.index = new ComponentIndex(classLoader);
        this.injector = new Injector(index);
    }

    public void setup() {
        platform.bind(injector::bind);
        log = injector.get(Log.class);
        injector.bind(Capabilities.class, capabilities);
        bus = injector.get(DomainEventBus.class);
        injector.bind(EventPublisher.class, bus);
        injector.bind(ControlCoreEvents.class, new ModEvents(bus));
        capabilities.decideIn(injector.get(ClashesService.class)
                .table("controlcore:capabilities", Text.key("controlcore.capabilities.clash_table", "Capabilities")));
        context = new ModuleContext(
                injector.get(SettingsProvider.class),
                capabilities,
                injector.get(CommandRegistrar.class),
                bus,
                injector.get(Scheduler.class),
                log);
        injector.bind(ModuleContext.class, context);
        injector.bind(KeyDetections.class, new KeyDetections() {
            @Override
            public KeyDetection viewedBy(PlayerId player) {
                return injector.get(KeyDetectionService.class).viewedBy(player);
            }

            @Override
            public void cancel(PlayerId player) {
                injector.get(KeyDetectionService.class).cancel(player);
            }
        });

        List<String> failures = new ArrayList<>();
        CommandRegistrar commands = context.commands();
        Texts texts = injector.get(Texts.class);
        each(
                ModCommand.class,
                failures,
                command -> commands.register(
                        CommandTexts.spec(command.spec(), texts),
                        CommandTexts.handler(
                                command.spec(),
                                commandContext -> ChangeContext.fromCommand(
                                        commandContext.sender(), () -> command.execute(commandContext)),
                                texts)));
        each(eventHandlerType(), failures, handler -> subscriptions.add(subscribe(handler)));
        each(FeatureModule.class, failures, module -> {
            if (module.isEnabled(context)) {
                module.setup(context);
                modules.add(module);
            } else {
                log.info("Module " + module.name() + " is disabled");
            }
        });
        if (!failures.isEmpty()) {
            failures.forEach(failure -> log.warn(failure));
            throw new IllegalStateException(
                    failures.size() + " component(s) could not be set up:\n- " + String.join("\n- ", failures));
        }

        platform.connect(bus);
        api = injector.get(ControlCoreApi.class);
        ControlCoreApiProvider.register(api);
        log.info("Set up on " + platform.name() + ": " + modules.size() + " module(s), " + subscriptions.size()
                + " event handler(s)");
    }

    public void start() {
        ModLookup mods = injector.get(ModLookup.class);
        for (Class<? extends ModPlatform> type : index.providers(ModPlatform.class)) {
            bindModPlatform(type, mods);
        }
        for (FeatureModule module : modules) {
            guarded("start module " + module.name(), () -> module.start(context));
        }
        Scheduler scheduler = context.scheduler();
        for (Class<? extends ModTask> type : index.providers(ModTask.class)) {
            guarded("schedule task " + type.getSimpleName(), () -> schedule(injector.get(type), scheduler));
        }
        // The smoke test waits for this line.
        note(() -> log.info("ControlCore started: setup ok"));
    }

    public void shutdown() {
        // A fatal error waits until everything else is cleaned up.
        List<Error> fatal = new ArrayList<>();
        if (api != null) {
            cleanUp(fatal, "unregister the API", () -> ControlCoreApiProvider.unregister(api));
            api = null;
        }
        scheduled.forEach(task -> cleanUp(fatal, "cancel a task", task::cancel));
        scheduled.clear();
        shutdownTasks.forEach(
                task -> cleanUp(fatal, "run task " + task.getClass().getSimpleName(), task::runOnStop));
        shutdownTasks.clear();
        reversed(modules).forEach(module -> cleanUp(fatal, "shut down module " + module.name(), module::shutdown));
        modules.clear();
        reversed(releaseActions).forEach(action -> cleanUp(fatal, "release a mod platform", action));
        releaseActions.clear();
        cleanUp(fatal, "clear the capabilities", capabilities::clear);
        subscriptions.forEach(subscription -> cleanUp(fatal, "close a subscription", subscription::close));
        subscriptions.clear();
        if (bus != null) {
            cleanUp(fatal, "clear the event bus", bus::clear);
        }
        throwFirst(fatal);
    }

    private static void throwFirst(List<Error> fatal) {
        if (fatal.isEmpty()) {
            return;
        }
        Error first = fatal.getFirst();
        fatal.stream().filter(other -> other != first).forEach(first::addSuppressed);
        throw first;
    }

    private void cleanUp(List<Error> fatal, String action, Runnable work) {
        try {
            guarded(action, work);
        } catch (Error e) {
            fatal.add(e);
        }
    }

    private <T> void each(Class<T> type, List<String> failures, Consumer<T> action) {
        for (Class<? extends T> implementation : index.providers(type)) {
            try {
                action.accept(injector.get(implementation));
            } catch (RuntimeException e) {
                failures.add(implementation.getName() + ": " + e.getMessage());
                log.error("Could not set up " + implementation.getName(), e);
            }
        }
    }

    private Subscription subscribe(ModEventHandler<?> handler) {
        return subscribeTyped(handler);
    }

    private <E extends DomainEvent> Subscription subscribeTyped(ModEventHandler<E> handler) {
        return bus.subscribe(handler.eventType(), handler::handle);
    }

    Capabilities capabilities() {
        return capabilities;
    }

    private void bindModPlatform(Class<? extends ModPlatform> type, ModLookup mods) {
        ModPlatform descriptor;
        try {
            descriptor = injector.get(type);
        } catch (RuntimeException e) {
            say("Could not create mod platform " + type.getName(), e);
            return;
        }
        if (!mods.isLoaded(descriptor.modId())) {
            note(() ->
                    log.debug(descriptor.modId() + " is not installed; " + type.getSimpleName() + " stays inactive"));
            return;
        }
        StagedBinding binding = new StagedBinding(descriptor.modId());
        try {
            descriptor.bind(binding);
            binding.commit();
        } catch (Throwable e) {
            List<Error> fatal = new ArrayList<>();
            binding.rollback(fatal);
            say("Integration with " + descriptor.modId() + " failed; it stays inactive", e);
            if (e instanceof Error error) {
                try {
                    Failures.throwIfFatal(error);
                } catch (Error first) {
                    fatal.addFirst(first);
                }
            }
            throwFirst(fatal);
            return;
        }
        note(() -> log.info("Integrated with " + descriptor.modId()));
    }

    private void schedule(ModTask task, Scheduler scheduler) {
        String failed = "Failed to run task " + task.getClass().getSimpleName();
        RepeatedFailure failures = new RepeatedFailure(System::nanoTime);
        // A fatal error goes on to the scheduler, which logs it.
        Runnable work = () -> {
            try {
                task.run();
                failures.succeeded();
            } catch (Throwable e) {
                Failures.throwIfFatal(e);
                failures.log(log, failed, e);
            }
        };
        TaskSchedule plan = task.schedule();
        scheduled.add(plan.period()
                .map(period -> task.takesTurns()
                        ? scheduler.schedule(plan.initialDelay(), period, work)
                        : scheduler.scheduleBeside(plan.initialDelay(), period, work))
                .orElseGet(() -> scheduler.runLater(plan.initialDelay(), work)));
        if (task.runOnShutdown()) {
            shutdownTasks.add(task);
        }
    }

    private void guarded(String action, Runnable work) {
        try {
            work.run();
        } catch (Throwable e) {
            say("Failed to " + action, e);
            Failures.throwIfFatal(e);
        }
    }

    /** A log that fails must not cost the clean-up that follows. */
    private void say(String message, Throwable failure) {
        note(() -> log.error(message, failure));
    }

    private void note(Runnable line) {
        try {
            line.run();
        } catch (Throwable broken) {
            // Nothing is left to say it with.
        }
    }

    @SuppressWarnings("unchecked")
    private static Class<ModEventHandler<?>> eventHandlerType() {
        return (Class<ModEventHandler<?>>) (Class<?>) ModEventHandler.class;
    }

    private static <T> List<T> reversed(List<T> items) {
        List<T> copy = new ArrayList<>(items);
        Collections.reverse(copy);
        return copy;
    }

    private final class StagedBinding implements CapabilityBinder {

        private final Map<Class<?>, Object> provided = new LinkedHashMap<>();
        private final List<Runnable> releases = new ArrayList<>();
        private final String modId;

        StagedBinding(String modId) {
            this.modId = modId;
        }

        @Override
        public <T> void provide(Class<T> capability, Supplier<? extends T> factory) {
            provided.put(capability, capability.cast(factory.get()));
        }

        @Override
        public <T> T service(Class<T> type) {
            return injector.get(type);
        }

        @Override
        public void onRelease(Runnable action) {
            releases.add(action);
        }

        void commit() {
            provided.forEach((capability, implementation) -> capabilities.offer(modId, capability, implementation));
            releaseActions.addAll(releases);
        }

        void rollback(List<Error> fatal) {
            reversed(releases).forEach(action -> cleanUp(fatal, "roll back a mod platform", action));
        }
    }
}
