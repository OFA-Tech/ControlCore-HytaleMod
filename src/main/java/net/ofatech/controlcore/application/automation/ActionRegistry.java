package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import net.ofatech.controlcore.api.ActionsApi;
import net.ofatech.controlcore.api.AutomationAction;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;
import net.ofatech.controlcore.domain.ports.mods.ModLookup;

@AutoService(ActionsApi.class)
public final class ActionRegistry implements ActionsApi {

    public record Fired(String trigger, Optional<PlayerId> player, Map<String, String> variables) {}

    private final Map<String, AutomationAction> actions = new ConcurrentHashMap<>();
    private final Map<String, String> triggers = new ConcurrentHashMap<>();
    private final Map<PrivateCommand, Object> privateCommands = new ConcurrentHashMap<>();
    private final CommandPaths paths;
    private final ModLookup mods;
    private volatile BiConsumer<String, Fired> listener = (id, fired) -> {};

    private record PrivateCommand(String mod, String path) {}

    public ActionRegistry(CommandPaths paths, ModLookup mods) {
        this.paths = paths;
        this.mods = mods;
    }

    @Override
    public void register(AutomationAction action) {
        if (action == null || action.work() == null) {
            throw new IllegalArgumentException("An automation action needs code to run (call run(...))");
        }
        actions.put(action.id(), action);
    }

    @Override
    public void unregister(String id) {
        if (id != null) {
            actions.remove(id.strip().toLowerCase(Locale.ROOT));
        }
    }

    @Override
    public Collection<AutomationAction> actions() {
        return List.copyOf(actions.values());
    }

    @Override
    public void registerTrigger(String modId, String key, String displayName) {
        String id = AutomationAction.of(modId, key).id();
        triggers.put(id, displayName == null || displayName.isBlank() ? id : displayName.strip());
    }

    @Override
    public void fire(String modId, String key, Optional<PlayerId> player, Map<String, String> variables) {
        String id = AutomationAction.of(modId, key).id();
        listener.accept(id, new Fired(id, player == null ? Optional.empty() : player, Map.copyOf(variables)));
    }

    @Override
    public Map<String, String> triggers() {
        return new TreeMap<>(triggers);
    }

    @Override
    public synchronized void keepPrivate(String modId, String command) {
        String mod = modId == null ? "" : modId.strip().toLowerCase(Locale.ROOT);
        if (!mod.matches("[a-z0-9][a-z0-9_.-]*(?::[a-z0-9][a-z0-9_.-]*)?")) {
            throw new IllegalArgumentException("Invalid automation mod id");
        }
        String path = paths.namedPath(command)
                .orElseThrow(
                        () -> new IllegalArgumentException("Expected a registered command path without arguments"));
        PrivateCommand entry = new PrivateCommand(mod, path);
        Object registration = new Object();
        if (privateCommands.putIfAbsent(entry, registration) != null) {
            return;
        }
        boolean registered = false;
        try {
            registered = mods.onStop(mod, () -> privateCommands.remove(entry, registration));
            if (!registered) {
                throw new IllegalArgumentException("Expected a loaded, unambiguous mod id");
            }
        } finally {
            if (!registered) {
                privateCommands.remove(entry, registration);
            }
        }
    }

    boolean privateCommand(String path) {
        return CommandPaths.covers("cc-msg", path)
                || CommandPaths.covers("cc-reply", path)
                || privateCommands.keySet().stream().anyMatch(entry -> CommandPaths.covers(entry.path(), path));
    }

    public Optional<AutomationAction> action(String id) {
        return Optional.ofNullable(actions.get(id.strip().toLowerCase(Locale.ROOT)));
    }

    void listen(BiConsumer<String, Fired> onFire) {
        this.listener = onFire;
    }
}
