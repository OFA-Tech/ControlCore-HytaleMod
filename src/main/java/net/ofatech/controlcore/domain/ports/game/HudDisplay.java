package net.ofatech.controlcore.domain.ports.game;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hud.HudPart;

public interface HudDisplay {

    CompletableFuture<Boolean> update(PlayerId player, Set<HudPart> hide, Set<HudPart> show);
}
