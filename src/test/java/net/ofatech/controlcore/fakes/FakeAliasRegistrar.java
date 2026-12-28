package net.ofatech.controlcore.fakes;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.command.AliasRegistrar;

public final class FakeAliasRegistrar implements AliasRegistrar {

    public final Map<String, String> targets = new ConcurrentHashMap<>();
    public volatile BiPredicate<PlayerId, String> mayRun;
    public volatile boolean refuses;

    @Override
    public Runnable register(String name, String command, BiPredicate<PlayerId, String> check) {
        if (refuses || targets.putIfAbsent(name, command) != null) {
            throw new IllegalStateException("Duplicate alias " + name);
        }
        mayRun = check;
        return () -> targets.remove(name);
    }
}
