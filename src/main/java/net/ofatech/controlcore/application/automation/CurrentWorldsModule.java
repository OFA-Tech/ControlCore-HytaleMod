package net.ofatech.controlcore.application.automation;

import com.google.auto.service.AutoService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerTuning;
import net.ofatech.controlcore.domain.ports.game.PlayerWorlds;
import net.ofatech.controlcore.domain.ports.game.Players;

/** Players already online when ControlCore starts ({@code /plugin load} or reload) entered before it listened. */
@AutoService(FeatureModule.class)
public final class CurrentWorldsModule implements FeatureModule {

    private final Players players;
    private final PlayerTuning tuning;
    private final PlayerWorlds worlds;

    public CurrentWorldsModule(Players players, PlayerTuning tuning, PlayerWorlds worlds) {
        this.players = players;
        this.tuning = tuning;
        this.worlds = worlds;
    }

    @Override
    public void start(ModuleContext context) {
        for (PlayerInfo player : players.online()) {
            tuning.worldOf(player.id()).ifPresent(world -> worlds.found(player.id(), world));
        }
    }
}
