package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandGate;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;
import net.ofatech.controlcore.domain.ports.system.Log;

/**
 * Stops the commands a player types, and the ones their keys run, while a mod has stopped them: only the commands
 * the mods leave open and the admin setting still run. A command we cannot place goes through, for Hytale to refuse.
 */
@AutoService(CommandChecks.class)
public final class PlayerActChecks implements CommandChecks, CommandGate.Rules {

    private final PlayerActService acts;
    private final CommandGate gate;
    private final PlayerActSettings settings;
    private final PlayerActNotice notice;
    private final CommandPaths paths;
    private final Log log;
    private volatile boolean pathFailureLogged;

    public PlayerActChecks(
            CommandGate gate,
            PlayerActService acts,
            PlayerActSettings settings,
            PlayerActNotice notice,
            CommandPaths paths,
            Log log) {
        this.acts = acts;
        this.gate = gate;
        this.settings = settings;
        this.notice = notice;
        this.paths = paths;
        this.log = log;
        gate.listen(this);
    }

    @Override
    public boolean mayRunFromControl(PlayerId player, String command) {
        if (!mayRun(player, command)) {
            return false;
        }
        gate.controlled(player, command);
        return true;
    }

    @Override
    public boolean mayRun(PlayerId player, String command) {
        List<PlayerActService.Stop> stops = acts.allStopping(player, PlayerAct.COMMAND);
        if (stops.isEmpty()) {
            return true;
        }
        Optional<String> typed = resolve(command);
        if (typed.isEmpty()) {
            return true;
        }
        Set<String> open = new HashSet<>(settings.commands());
        stops.forEach(stop -> open.addAll(stop.wayOut()));
        if (open.stream().anyMatch(entry -> covers(named(entry), typed.get()))) {
            return true;
        }
        notice.tell(player, stops);
        return false;
    }

    /** An entry written with an alias means the command it names; one that names a subcommand that is not there stays as written. */
    private String named(String entry) {
        return resolve(entry).filter(path -> words(path) == words(entry)).orElse(entry);
    }

    private static int words(String text) {
        return text.split(" ").length;
    }

    /** The entry is the command or a parent of it: {@code ghost} allows {@code ghost return}, not the other way. */
    private static boolean covers(String entry, String path) {
        return path.equals(entry) || path.startsWith(entry + " ");
    }

    /** Never logs the text: it may be a private message. */
    private Optional<String> resolve(String command) {
        try {
            return paths.resolve(command);
        } catch (RuntimeException e) {
            if (!pathFailureLogged) {
                pathFailureLogged = true;
                log.error("Could not place a command of a stopped player", Failures.withoutText(e));
            }
            return Optional.empty();
        }
    }
}
