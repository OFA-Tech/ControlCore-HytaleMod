package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;

/** Hytale's answer per player and command, such as {@code warp set}. A command nobody set cannot be found. */
public final class FakeCommandPermissions implements CommandPermissions {

    private final Map<String, Boolean> answers = new ConcurrentHashMap<>();
    public volatile boolean fails;

    public void set(PlayerId player, String command, boolean may) {
        answers.put(player + "|" + command, may);
    }

    public void grantWarps(PlayerId player) {
        for (String command : List.of("warp list", "warp go", "warp set", "warp remove")) {
            set(player, command, true);
        }
    }

    @Override
    public Optional<Boolean> may(PlayerId player, List<String> command) {
        if (fails) {
            throw new IllegalStateException("the permission module is down");
        }
        return Optional.ofNullable(answers.get(player + "|" + String.join(" ", command)));
    }
}
