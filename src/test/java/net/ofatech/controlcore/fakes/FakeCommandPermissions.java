package net.ofatech.controlcore.fakes;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;

/**
 * Hytale's answer per player and command, such as {@code warp set}. A command nobody set cannot be found. A variant
 * is named by its parent and its arguments, such as {@code spawn <1>}.
 */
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

    /** What Hytale gives a world editor and an admin, and the permission to send others. */
    public void grantSpawn(PlayerId player) {
        for (String command : List.of("spawn", "spawn <1>", "spawn set", "spawn set default")) {
            set(player, command, true);
        }
    }

    /** What Hytale gives a world editor: the time of day, its four named times and the pause. */
    public void grantTime(PlayerId player) {
        for (String command :
                List.of("time", "time <1>", "time dawn", "time midday", "time dusk", "time midnight", "time pause")) {
            set(player, command, true);
        }
    }

    /** What Hytale gives a world editor: to see, to set and to reset the weather. */
    public void grantWeather(PlayerId player) {
        for (String command : List.of("weather get", "weather set", "weather reset")) {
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

    @Override
    public Optional<Boolean> mayVariant(PlayerId player, List<String> command, int requiredArguments) {
        return may(player, List.of(String.join(" ", command) + " <" + requiredArguments + ">"));
    }
}
