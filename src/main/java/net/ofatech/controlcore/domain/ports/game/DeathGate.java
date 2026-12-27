package net.ofatech.controlcore.domain.ports.game;

import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.DeathRules.Outcome;

public interface DeathGate {

    interface Rules {
        Outcome outcome(PlayerId player, String world, boolean gameKeepsItems);
    }

    /** A death that happened on the world thread: small and immutable, queued for the automation worker. */
    record DeathEvent(PlayerId player, String playerName, String world, String cause, String killer) {}

    @FunctionalInterface
    interface DeathObserver {
        void onDeath(DeathEvent event);

        DeathObserver NONE = event -> {};
    }

    DeathGate NONE = rules -> {};

    void listen(Rules rules);

    /** The world thread just observed this death; enqueue it for the automation worker, never block. */
    default void observe(DeathObserver watcher) {}
}
