package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.PlayerActsApi;
import net.ofatech.controlcore.api.PlayerGuard;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.players.PlayerActService;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

@AutoService(PlayerActsApi.class)
public final class PlayerActsApiService implements PlayerActsApi {

    private final PlayerActService acts;
    private final ClaimService claims;
    private final Optional<PlayerId> who;

    public PlayerActsApiService(PlayerActService acts, ClaimService claims) {
        this(acts, claims, Optional.empty());
    }

    private PlayerActsApiService(PlayerActService acts, ClaimService claims, Optional<PlayerId> who) {
        this.acts = acts;
        this.claims = claims;
        this.who = who;
    }

    @Override
    public PlayerActsApi actingFor(PlayerId player) {
        return new PlayerActsApiService(acts, claims, Optional.of(Objects.requireNonNull(player, "player")));
    }

    @Override
    public Subscription guard(String modId, PlayerGuard guard, Set<String> wayOut) {
        if (who.isPresent()) {
            throw new UnsupportedOperationException("A guard is a mod's own rule: register it without actingFor");
        }
        return acts.guard(modId, guard, wayOut);
    }

    @Override
    public boolean may(PlayerId player, PlayerAct act) {
        Objects.requireNonNull(player, "player");
        if (!who.equals(Optional.of(player)) && !claims.mayManage(who)) {
            return false;
        }
        return act == PlayerAct.CLAIM_TRUST && claims.adminMode(player) && claims.mayManage(Optional.of(player))
                || acts.stopping(player, act).isEmpty();
    }
}
