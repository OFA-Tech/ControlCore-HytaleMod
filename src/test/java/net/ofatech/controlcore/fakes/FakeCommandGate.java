package net.ofatech.controlcore.fakes;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandGate;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;

public final class FakeCommandGate implements CommandGate {

    public volatile Rules rules;
    private Observer observer;
    private final FakePlayers players;
    private final CommandPaths paths;
    public boolean denied;
    public boolean cancelNext;

    public FakeCommandGate(FakePlayers players, CommandPaths paths) {
        this.players = players;
        this.paths = paths;
    }

    @Override
    public void listen(Rules rules) {
        this.rules = rules;
    }

    @Override
    public void observe(Observer observer) {
        this.observer = observer;
    }

    @Override
    public void controlled(PlayerId player, String command) {
        if (observer != null && observer.watching() && !denied) {
            players.find(player)
                    .ifPresent(
                            info -> paths.resolve(command).ifPresent(path -> observer.ran(player, info.name(), path)));
        }
    }

    /** What the player types, with the leading slash; true when the game would still run it. */
    public boolean types(PlayerId player, String message) {
        if (!message.startsWith("/")) {
            return true;
        }
        String command = message.substring(1);
        if (rules != null && !rules.mayRun(player, command)) {
            return false;
        }
        if (cancelNext) {
            cancelNext = false;
        } else {
            controlled(player, command);
        }
        return true;
    }
}
