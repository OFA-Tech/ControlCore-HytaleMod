package net.ofatech.controlcore.application.worlds;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import net.ofatech.controlcore.api.PlayerMovementApi;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(PlayerMovementApi.class)
public final class PlayerMovementApiService implements PlayerMovementApi {

    private final WorldsService worlds;
    private final MovementFactors factors;
    private final Players players;
    private final ClaimService claims;
    private final Optional<PlayerId> who;

    public PlayerMovementApiService(
            WorldsService worlds, MovementFactors factors, Players players, ClaimService claims) {
        this(worlds, factors, players, claims, Optional.empty());
    }

    private PlayerMovementApiService(
            WorldsService worlds,
            MovementFactors factors,
            Players players,
            ClaimService claims,
            Optional<PlayerId> who) {
        this.worlds = worlds;
        this.factors = factors;
        this.players = players;
        this.claims = claims;
        this.who = who;
    }

    @Override
    public PlayerMovementApi actingFor(PlayerId player) {
        return new PlayerMovementApiService(
                worlds, factors, players, claims, Optional.of(Objects.requireNonNull(player, "player")));
    }

    @Override
    public Result<Subscription> set(String modId, String name, PlayerId player, Stat stat, double factor) {
        mayWrite();
        Objects.requireNonNull(modId, "modId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(player, "player");
        Objects.requireNonNull(stat, "stat");
        if (!(factor >= 0 && factor <= WorldsService.MOST_RATIO)) {
            return Result.failure(Error.validation(
                    "Movement.BadFactor",
                    Text.key("controlcore.errors.movement.bad_factor", "A speed or jump factor is 0 to 5.")));
        }
        if (name.isBlank()
                || name.length() > MovementFactors.NAME_LENGTH
                || name.chars().anyMatch(Character::isISOControl)) {
            return Result.failure(Error.validation(
                    "Movement.BadName",
                    Text.key(
                            "controlcore.errors.movement.bad_name",
                            "A factor's name is 1 to 40 characters, with no control characters.")));
        }
        if (players.find(player).isEmpty()) {
            return Result.failure(Error.notFound(
                    "Movement.NotOnline",
                    Text.key("controlcore.errors.movement.not_online", "That player is not online.")));
        }
        if (!factors.running(modId)) {
            return Result.failure(Error.forbidden(
                    "Movement.ModNotRunning",
                    Text.key("controlcore.errors.movement.mod_not_running", "That mod is not running.")));
        }
        long serial = factors.put(modId, name, player, stat, factor);
        if (serial == 0) {
            return Result.failure(Error.conflict(
                    "Movement.TooMany",
                    Text.key(
                            "controlcore.errors.movement.too_many",
                            "A player can have 16 factors on speed and 16 on jump.")));
        }
        worlds.tune(player);
        return Result.success(() -> {
            if (factors.removeIfStill(modId, name, player, stat, serial)) {
                worlds.tune(player);
            }
        });
    }

    @Override
    public boolean remove(String modId, String name, PlayerId player, Stat stat) {
        mayWrite();
        boolean removed = factors.remove(modId, name, player, stat);
        if (removed) {
            worlds.tune(player);
        }
        return removed;
    }

    @Override
    public int removeAll(String modId, PlayerId player) {
        mayWrite();
        int removed = factors.removeAll(modId, player);
        if (removed > 0) {
            worlds.tune(player);
        }
        return removed;
    }

    @Override
    public void refresh(PlayerId player) {
        mayWrite();
        worlds.tune(player);
    }

    @Override
    public List<Multiplier> list(PlayerId player) {
        return sees(player) ? factors.list(player) : List.of();
    }

    @Override
    public Effective effective(PlayerId player, Stat stat) {
        if (!sees(player)) {
            return new Effective(stat, 100, false, List.of(), 1.0);
        }
        return new Effective(
                stat,
                worlds.adminPercent(player, stat),
                worlds.frozen(player),
                factors.list(player, stat),
                worlds.ratio(player, stat));
    }

    private void mayWrite() {
        if (who.isPresent()) {
            throw new UnsupportedOperationException("Add a factor as the mod itself: use the API without actingFor");
        }
    }

    private boolean sees(PlayerId player) {
        return who.isEmpty() || who.get().equals(player) || claims.mayManage(who);
    }
}
