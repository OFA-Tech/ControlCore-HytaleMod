package net.ofatech.controlcore.application.claims;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.blocks.CurrentChange;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.players.PlayerActService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.LandGate;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.system.Clock;

/** Holds the hand of a player to the claims. */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class LandRules implements ModEventHandler<PlayerLeft>, LandGate.Rules {

    // Hitting a block asks several times a second.
    private static final Duration QUIET = Duration.ofSeconds(3);

    private final ClaimService claims;
    private final CurrentChange current;
    private final PlayerDirectory directory;
    private final Texts texts;
    private final Messenger messenger;
    private final Clock clock;
    private final Map<PlayerId, Instant> told = new ConcurrentHashMap<>();

    public LandRules(
            LandGate gate,
            ClaimService claims,
            CurrentChange current,
            PlayerDirectory directory,
            Texts texts,
            Messenger messenger,
            Clock clock) {
        this.claims = claims;
        this.current = current;
        this.directory = directory;
        this.texts = texts;
        this.messenger = messenger;
        this.clock = clock;
        gate.listen(this);
    }

    @Override
    public boolean mayChange(Optional<PlayerId> player, Set<ChunkSpot> spots) {
        return alreadyAsked(spots) || spots.stream().allMatch(spot -> may(player, spot, Trust.BUILD));
    }

    @Override
    public boolean wouldRefuse(Optional<PlayerId> player, Set<ChunkSpot> spots) {
        return !alreadyAsked(spots)
                && spots.stream()
                        .anyMatch(spot ->
                                claims.refusing(player, spot, Trust.BUILD).isPresent());
    }

    // The claims allowed this machine before the game's own event went out, which may name nobody.
    private boolean alreadyAsked(Set<ChunkSpot> spots) {
        return current.get()
                .filter(change -> change.cells().stream()
                        .map(BlockSpot::chunk)
                        .collect(Collectors.toSet())
                        .containsAll(spots))
                .isPresent();
    }

    @Override
    public boolean mayUse(PlayerId player, ChunkSpot spot) {
        return may(Optional.of(player), spot, Trust.USE);
    }

    private boolean may(Optional<PlayerId> player, ChunkSpot spot, Trust needed) {
        Optional<ClaimService.Refusal> refusal = claims.refusal(player, spot, needed);
        refusal.ifPresent(no -> player.ifPresent(id -> tell(id, no)));
        return refusal.isEmpty();
    }

    private void tell(PlayerId player, ClaimService.Refusal refusal) {
        Claim claim = refusal.claim();
        Instant now = clock.now();
        Instant last = told.get(player);
        if (last != null && now.isBefore(last.plus(QUIET))) {
            return;
        }
        told.put(player, now);
        Translator tr = texts.forPlayer(Optional.of(player));
        String owner = claim.owner().map(directory::nameOf).orElseGet(() -> tr.t("controlcore.claims.server"));
        String why = refusal.stop().flatMap(PlayerActService.Stop::reason).orElse("");
        messenger.send(
                player, (tr.t("controlcore.claims.refused", "name", claim.name(), "owner", owner) + " " + why).strip());
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        told.remove(event.player().id());
    }
}
