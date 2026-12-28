package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.TeleportGuard;
import net.ofatech.controlcore.api.TeleportRequestsApi;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.application.hub.ModCode;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.event.TeleportRequestAccepted;
import net.ofatech.controlcore.domain.event.TeleportRequestEnded;
import net.ofatech.controlcore.domain.event.TeleportRequestMade;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Teleport requests. There is one per sender, and every change to it is a single compare-and-swap, so no lock is held
 * while a player is told, an event is published or a mod's guard is asked. A request the receiver ignores is kept only
 * so the sender cannot tell: the receiver is never told and no event names it.
 */
@SuppressWarnings("rawtypes")
@AutoService({FeatureModule.class, ModEventHandler.class})
public final class TeleportRequestService implements FeatureModule, ModEventHandler<PlayerLeft> {

    private static final Duration EVERY = Duration.ofSeconds(1);
    private static final Duration LASTS = Duration.ofSeconds(60);
    private static final Duration AGAIN = Duration.ofSeconds(30);
    private static final Duration ANSWER = Duration.ofSeconds(10);

    private enum Stage {
        OPEN,
        CHECKING,
        WAITING,
        MOVING
    }

    private record Pending(
            PlayerId from,
            PlayerId to,
            boolean here,
            boolean hidden,
            String world,
            Instant ends,
            Stage stage,
            PlayerAdmin.Spot start,
            Instant moveAt,
            // Shared by every stage of one request: the traveller is given a guard's reason once, however often the
            // answer is tried.
            AtomicBoolean reasoned) {

        PlayerId traveller() {
            return here ? to : from;
        }

        PlayerId other() {
            return here ? from : to;
        }

        boolean involves(PlayerId player) {
            return from.equals(player) || to.equals(player);
        }

        /** Every stage has its last moment, {@code ends}, so a world that never answers holds nothing for ever. */
        Pending in(Stage next, PlayerAdmin.Spot where, Instant when, Instant last) {
            return new Pending(from, to, here, hidden, world, last, next, where, when, reasoned);
        }
    }

    private record Pair(PlayerId from, PlayerId to) {}

    private record Asked(String modId, TeleportGuard guard, ModCode code) {}

    private final PlayerActRefusals stops;
    private final MessageService messages;
    private final PlayerModeration moderation;
    private final PlayerContext context;
    private final PlayerAdmin admin;
    private final ClaimService claims;
    private final Messenger messenger;
    private final Texts texts;
    private final Clock clock;
    private final Scheduler scheduler;
    private final EventPublisher publisher;
    private final ModNames modNames;
    private final Log log;
    private final TeleportSettings settings;
    private final Map<PlayerId, Pending> pending = new ConcurrentHashMap<>();
    private final Map<Pair, Instant> askAgain = new ConcurrentHashMap<>();
    private final Map<Runnable, Instant> unmoved = new ConcurrentHashMap<>();
    private final List<Asked> guards = new CopyOnWriteArrayList<>();
    private Scheduler.ScheduledTask task;

    public TeleportRequestService(
            MessageService messages,
            PlayerModeration moderation,
            PlayerContext context,
            PlayerAdmin admin,
            ClaimService claims,
            Messenger messenger,
            Texts texts,
            Clock clock,
            Scheduler scheduler,
            EventPublisher publisher,
            ModNames modNames,
            Log log,
            TeleportSettings settings,
            PlayerActRefusals stops) {
        this.stops = stops;
        this.messages = messages;
        this.moderation = moderation;
        this.context = context;
        this.admin = admin;
        this.claims = claims;
        this.messenger = messenger;
        this.texts = texts;
        this.clock = clock;
        this.scheduler = scheduler;
        this.publisher = publisher;
        this.modNames = modNames;
        this.log = log;
        this.settings = settings;
    }

    @Override
    public void setup(ModuleContext moduleContext) {}

    @Override
    public void start(ModuleContext moduleContext) {
        task = scheduler.schedule(EVERY, EVERY, this::tick);
    }

    @Override
    public void shutdown() {
        if (task != null) {
            task.cancel();
        }
        pending.clear();
    }

    public Optional<PlayerId> online(String nameOrId) {
        return messages.online(nameOrId);
    }

    public String name(PlayerId player) {
        return messages.name(player);
    }

    public Result<PlayerId> ask(PlayerId from, PlayerId to, boolean here) {
        if (!settings.on()) {
            return failure("Off");
        }
        Optional<Error> stopped = stops.refusal(from, PlayerAct.TRAVEL);
        if (stopped.isPresent()) {
            return Result.failure(stopped.get());
        }
        if (from.equals(to)) {
            return failure("Self");
        }
        if (messages.online(from.value().toString()).isEmpty()
                || messages.online(to.value().toString()).isEmpty()
                || messages.hidden(from, to)) {
            return failure("NotOnline");
        }
        if (messages.ignored(from).contains(to)) {
            return MessageService.failure("YouIgnoreThem");
        }
        String world = context.current(from).world();
        Pending request = new Pending(
                from,
                to,
                here,
                messages.ignored(to).contains(from) || !settings.accepts(to),
                world,
                clock.now().plus(LASTS),
                Stage.OPEN,
                null,
                null,
                new AtomicBoolean());
        Optional<String> no = blocked(request);
        if (no.isPresent()) {
            return failure(no.get());
        }
        Instant again = askAgain.get(new Pair(from, to));
        if (again != null && clock.now().isBefore(again)) {
            return failure("TooSoon");
        }
        Pending theirs = pending.get(to);
        if (theirs != null && theirs.to().equals(from) && !theirs.hidden()) {
            return failure("HasOpen");
        }
        if (pending.putIfAbsent(from, request) != null) {
            return failure("HasOpen");
        }
        askAgain.put(new Pair(from, to), clock.now().plus(AGAIN));
        if (!request.hidden()) {
            publisher.publish(new TeleportRequestMade(from, to));
            tell(to, here ? "controlcore.teleport.wants_you" : "controlcore.teleport.wants_to_come", from);
        }
        return Result.success(to);
    }

    public Result<PlayerId> accept(PlayerId player, PlayerId from) {
        Pending request = pending.get(from);
        if (!answerable(request, player)) {
            return failure("NoRequest");
        }
        Optional<String> no = settings.on() ? blocked(request) : Optional.of("Off");
        if (no.isPresent()) {
            return failure(no.get());
        }
        // The one who answers and the one who moves: a stopped traveller must not be carried by a friend's answer.
        Optional<Error> stopped = stops.refusal(player, PlayerAct.TRAVEL);
        if (stopped.isPresent()) {
            return Result.failure(stopped.get());
        }
        // The traveller's reason is theirs: the one answering gets a general sentence in their own language.
        if (!request.traveller().equals(player) && stops.tellIfStopped(request.traveller(), PlayerAct.TRAVEL)) {
            return notThere();
        }
        Pending checking = request.in(Stage.CHECKING, null, null, clock.now().plus(ANSWER));
        if (!pending.replace(from, request, checking)) {
            return failure("NoRequest");
        }
        AtomicReference<String> why = new AtomicReference<>();
        arrival(checking, why)
                .thenCompose(there -> admin.spot(checking.traveller())
                        .thenAccept(here -> accepted(request, checking, there, here, why.get())))
                .whenComplete((done, failed) -> {
                    if (failed != null) {
                        log.error("Could not check a teleport request", failed);
                        pending.replace(from, checking, request);
                    }
                });
        return Result.success(from);
    }

    public Result<PlayerId> deny(PlayerId player, PlayerId from) {
        Pending request = pending.get(from);
        if (!answerable(request, player) || !end(request)) {
            return failure("NoRequest");
        }
        tell(from, "controlcore.teleport.said_no", player);
        return Result.success(from);
    }

    public Result<PlayerId> cancel(PlayerId player) {
        Pending request = pending.get(player);
        if (request == null || !end(request)) {
            return failure("NoRequest");
        }
        if (!request.hidden()) {
            tell(request.to(), "controlcore.teleport.took_back", player);
        }
        return Result.success(request.to());
    }

    /** Who is waiting for this player to answer. */
    public List<PlayerId> incoming(PlayerId player) {
        return pending.values().stream()
                .filter(request -> answerable(request, player))
                .map(Pending::from)
                .toList();
    }

    public List<TeleportRequestsApi.Request> open(PlayerId player) {
        return pending.values().stream()
                .filter(request ->
                        request.from().equals(player) || (request.to().equals(player) && !request.hidden()))
                .map(request -> new TeleportRequestsApi.Request(
                        request.from(), request.to(), request.here(), request.stage() != Stage.OPEN))
                .toList();
    }

    public Subscription guard(String modId, TeleportGuard guard) {
        Guard.notBlank(modId, "modId");
        Guard.notNull(guard, "guard");
        Asked asked = new Asked(modId, guard, new ModCode("The teleport guard", modId, modNames, log));
        guards.add(asked);
        return () -> guards.removeIf(other -> other == asked);
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        PlayerId left = event.player().id();
        pending.values().stream()
                .filter(request -> request.involves(left))
                .toList()
                .forEach(request -> stop(request, "controlcore.teleport.ended.left"));
    }

    private boolean answerable(Pending request, PlayerId player) {
        return request != null
                && request.to().equals(player)
                && !request.hidden()
                && request.stage() == Stage.OPEN
                && clock.now().isBefore(request.ends());
    }

    /** Why this request cannot go on, if it cannot. */
    private Optional<String> blocked(Pending request) {
        PlayerContext.Context first = context.current(request.from());
        PlayerContext.Context second = context.current(request.to());
        if (!first.world().equals(second.world()) || !first.world().equals(request.world())) {
            return Optional.of("OtherWorld");
        }
        if (settings.closed(request.world())) {
            return Optional.of("ClosedWorld");
        }
        if (first.inCombat() || second.inCombat()) {
            return Optional.of("InCombat");
        }
        return moderation.frozen(request.traveller()) ? Optional.of("Frozen") : Optional.empty();
    }

    /**
     * Where the traveller would arrive now, or empty when they may not. The traveller is looked at last, right before
     * the move.
     */
    private CompletableFuture<Optional<PlayerAdmin.Spot>> arrival(Pending request, AtomicReference<String> why) {
        // Inside the chain, so a world that throws instead of answering fails the future.
        return CompletableFuture.completedFuture(request)
                .thenCompose(asked -> admin.stance(asked.other()))
                .thenCompose(other -> admin.stance(request.traveller()).thenApply(self -> {
                    Optional<PlayerAdmin.Spot> start = self.filter(stance -> !stance.dead() && !stance.mounted())
                            .map(PlayerAdmin.Stance::spot);
                    return other.filter(stance -> !stance.dead() && stance.firmGround())
                            .map(PlayerAdmin.Stance::spot)
                            .filter(spot -> start.isPresent() && mayArrive(request, start.get(), spot, why));
                }));
    }

    /** {@code why} is given the reason of the first guard that says no, when it has one. */
    private boolean mayArrive(
            Pending request, PlayerAdmin.Spot start, PlayerAdmin.Spot spot, AtomicReference<String> why) {
        BlockSpot from = block(start);
        BlockSpot to = block(spot);
        PlayerId traveller = request.traveller();
        if (!claims.readable()) {
            return false;
        }
        boolean claimed = claims.refusing(
                        Optional.of(traveller), ChunkSpot.ofBlock(to.world(), to.x(), to.z()), Trust.USE)
                .filter(claim ->
                        claim.owner().isPresent() && !claim.owner().get().equals(request.other()))
                .isPresent();
        if (claimed) {
            return false;
        }
        for (Asked asked : guards) {
            Optional<Boolean> answer =
                    asked.code().ask("mayTravel", () -> asked.guard().mayTravel(traveller, request.other(), from, to));
            if (answer.orElse(false)) {
                continue;
            }
            // A guard that threw said nothing on purpose, so it is not asked why; the ones after it are not asked.
            if (answer.isPresent()) {
                reasonFor(asked, traveller, from).ifPresent(why::set);
            }
            return false;
        }
        return true;
    }

    /** A guard's reason, as one line of at most 200 characters; neither the other player nor the place is given. */
    private static Optional<String> reasonFor(Asked asked, PlayerId traveller, BlockSpot from) {
        return asked.code()
                .ask("reasonFor", () -> asked.guard().reasonFor(traveller, from))
                .flatMap(reason -> reason)
                .map(text -> PlainText.oneLine(text, PlainText.MAX_REASON))
                .filter(text -> !text.isEmpty());
    }

    /**
     * A guard said no. The traveller alone may be given its reason, once per request: when they are the one answering
     * it takes the place of the general sentence, otherwise the one answering reads only the general sentence.
     */
    private void refused(Pending request, String reason) {
        PlayerId traveller = request.traveller();
        boolean told = reason != null && request.reasoned().compareAndSet(false, true);
        if (!(told && traveller.equals(request.to()))) {
            tell(request.to(), "controlcore.teleport.not_there", request.from());
        }
        if (told) {
            messenger.send(traveller, reason);
        }
    }

    private static BlockSpot block(PlayerAdmin.Spot spot) {
        return new BlockSpot(
                spot.world(), (int) Math.floor(spot.x()), (int) Math.floor(spot.y()), (int) Math.floor(spot.z()));
    }

    private void accepted(
            Pending open,
            Pending checking,
            Optional<PlayerAdmin.Spot> there,
            Optional<PlayerAdmin.Spot> start,
            String why) {
        if (there.isEmpty() || start.isEmpty()) {
            if (pending.replace(checking.from(), checking, open)) {
                refused(checking, why);
            }
            return;
        }
        if (!clock.now().isBefore(checking.ends())) {
            return;
        }
        Duration wait = settings.waitTime();
        Instant moveAt = clock.now().plus(wait);
        Pending waiting = checking.in(Stage.WAITING, start.get(), moveAt, moveAt.plus(ANSWER));
        if (!pending.replace(checking.from(), checking, waiting)) {
            return;
        }
        publisher.publish(new TeleportRequestAccepted(waiting.from(), waiting.to()));
        if (wait.isZero()) {
            move(waiting);
            return;
        }
        tell(waiting.traveller(), "controlcore.teleport.wait", waiting.other(), "seconds", wait.toSeconds());
    }

    private void tick() {
        Instant now = clock.now();
        askAgain.values().removeIf(until -> !now.isBefore(until));
        unmoved.forEach((giveUp, until) -> {
            if (!now.isBefore(until)) {
                giveUp.run();
            }
        });
        for (Pending request : List.copyOf(pending.values())) {
            try {
                look(request, now);
            } catch (RuntimeException e) {
                // One request's world must not keep the others from being looked at.
                log.error("Could not look at a teleport request", e);
            }
        }
    }

    private void look(Pending request, Instant now) {
        // First, so a request runs out whatever the checks below throw.
        if (!now.isBefore(request.ends())) {
            stop(request, "controlcore.teleport.ended.ran_out");
            return;
        }
        Optional<String> no = settings.on() ? blocked(request) : Optional.of("Off");
        if (no.isPresent()) {
            stop(request, "controlcore.teleport.ended." + reason(no.get()));
        } else if (request.stage() != Stage.MOVING) {
            watch(request, now);
        }
    }

    private static String reason(String code) {
        return switch (code) {
            case "InCombat" -> "combat";
            case "OtherWorld" -> "world";
            case "Frozen" -> "frozen";
            default -> "off";
        };
    }

    /** Ends the request if somebody died or the traveller walked away, and moves them when the wait is over. */
    private void watch(Pending request, Instant now) {
        admin.stance(request.traveller())
                .thenCombine(admin.stance(request.other()), (traveller, other) -> {
                    boolean died = traveller.map(PlayerAdmin.Stance::dead).orElse(false)
                            || other.map(PlayerAdmin.Stance::dead).orElse(false);
                    if (died) {
                        stop(request, "controlcore.teleport.ended.died");
                    } else if (request.stage() == Stage.WAITING) {
                        if (traveller
                                .filter(stance -> moved(request.start(), stance.spot()))
                                .isPresent()) {
                            stop(request, "controlcore.teleport.ended.moved");
                        } else if (!now.isBefore(request.moveAt())) {
                            move(request);
                        }
                    }
                    return null;
                })
                .whenComplete((done, failed) -> {
                    if (failed != null) {
                        log.error("Could not watch a teleport request", failed);
                    }
                });
    }

    private static boolean moved(PlayerAdmin.Spot from, PlayerAdmin.Spot to) {
        double x = to.x() - from.x();
        double y = to.y() - from.y();
        double z = to.z() - from.z();
        return !from.world().equals(to.world()) || x * x + y * y + z * z > 1;
    }

    /**
     * Everything is checked again here, because the wait gave all of it time to change. Whoever removes the request
     * first decides: after it ran out or was ended, a late answer moves nobody.
     */
    private void move(Pending request) {
        Pending moving = request.in(
                Stage.MOVING, request.start(), request.moveAt(), clock.now().plus(ANSWER));
        if (!clock.now().isBefore(request.ends()) || !pending.replace(request.from(), request, moving)) {
            return;
        }
        AtomicReference<String> why = new AtomicReference<>();
        arrival(moving, why)
                .whenComplete((there, failed) -> logged(() -> {
                    boolean may = failed == null
                            && there.isPresent()
                            && blocked(moving).isEmpty();
                    if (failed != null) {
                        log.error("Could not teleport for a request", failed);
                    }
                    if (clock.now().isBefore(moving.ends()) && pending.remove(moving.from(), moving)) {
                        finish(moving, may ? there : Optional.empty(), why.get());
                    }
                }));
    }

    /** A future's callback swallows what it throws. */
    private void logged(Runnable work) {
        try {
            work.run();
        } catch (Throwable e) {
            log.error("Could not finish a teleport request", e);
            Failures.throwIfFatal(e);
        }
    }

    private void finish(Pending request, Optional<PlayerAdmin.Spot> there, String why) {
        CompletableFuture.completedFuture(there)
                .thenCompose(to -> to.map(spot -> moveTo(request.traveller(), spot))
                        .orElseGet(() -> CompletableFuture.completedFuture(false)))
                .whenComplete((done, failed) -> logged(() -> {
                    if (failed != null) {
                        log.error("Could not teleport for a request", failed);
                    }
                    // Published first: telling a player may fail.
                    if (!request.hidden()) {
                        publisher.publish(new TeleportRequestEnded(request.from(), request.to()));
                    }
                    if (failed != null || !done) {
                        tell(request.traveller(), "controlcore.teleport.not_there", request.other());
                        // After the general sentence, once per request. A reason only exists when a guard said no, and
                        // then nobody was moved, so a failed move never has one.
                        if (why != null && request.reasoned().compareAndSet(false, true)) {
                            messenger.send(request.traveller(), why);
                        }
                    }
                }));
    }

    /** Gives up on a world that takes the move and never runs it; a move that runs after that moves nobody. */
    private CompletableFuture<Boolean> moveTo(PlayerId traveller, PlayerAdmin.Spot spot) {
        AtomicBoolean claimed = new AtomicBoolean();
        CompletableFuture<Boolean> outcome = new CompletableFuture<>();
        Runnable giveUp = () -> {
            if (claimed.compareAndSet(false, true)) {
                outcome.complete(false);
            }
        };
        Instant until = clock.now().plus(ANSWER);
        // The clock is asked too: a world may get to the move before our next tick does. So is the travel check, as
        // the wait gave a guard time to stop the traveller; they are told why, the other player is not.
        CompletableFuture<Boolean> moving = admin.teleportTo(
                traveller,
                spot,
                () -> clock.now().isBefore(until)
                        && !stops.tellIfStopped(traveller, PlayerAct.TRAVEL)
                        && claimed.compareAndSet(false, true));
        unmoved.put(giveUp, until);
        outcome.whenComplete((done, failed) -> unmoved.remove(giveUp));
        moving.whenComplete((done, failed) -> {
            if (failed != null) {
                outcome.completeExceptionally(failed);
            } else {
                outcome.complete(done);
            }
        });
        return outcome;
    }

    private boolean end(Pending request) {
        if (!pending.remove(request.from(), request)) {
            return false;
        }
        if (!request.hidden()) {
            publisher.publish(new TeleportRequestEnded(request.from(), request.to()));
        }
        return true;
    }

    private void stop(Pending request, String why) {
        if (end(request)) {
            tell(request.from(), why, request.to());
            if (!request.hidden()) {
                tell(request.to(), why, request.from());
            }
        }
    }

    private void tell(PlayerId player, String key, PlayerId about, Object... more) {
        Object[] values = new Object[more.length + 2];
        values[0] = "player";
        values[1] = name(about);
        System.arraycopy(more, 0, values, 2, more.length);
        messenger.send(player, texts.forPlayer(Optional.of(player)).t(key, values));
    }

    private static <T> Result<T> notThere() {
        return Result.failure(Error.forbidden(
                "Teleport.NotThere", Text.key("controlcore.teleport.not_there", "You can't teleport there")));
    }

    public static <T> Result<T> failure(String code) {
        Text text = switch (code) {
            case "Off" -> Text.key("controlcore.errors.teleport.off", "Teleport requests are turned off.");
            case "Self" -> Text.key("controlcore.errors.teleport.self", "That is you.");
            case "NotOnline" -> Text.key("controlcore.errors.teleport.not_online", "That player is not online.");
            case "OtherWorld" ->
                Text.key("controlcore.errors.teleport.other_world", "That player is in another world.");
            case "ClosedWorld" ->
                Text.key("controlcore.errors.teleport.closed_world", "Teleport requests are turned off in this world.");
            case "InCombat" -> Text.key("controlcore.errors.teleport.in_combat", "Not during a fight.");
            case "Frozen" -> Text.key("controlcore.errors.teleport.frozen", "A frozen player cannot be moved.");
            case "TooSoon" ->
                Text.key("controlcore.errors.teleport.too_soon", "Wait a little before asking that player again.");
            case "HasOpen" ->
                Text.key(
                        "controlcore.errors.teleport.has_open",
                        "There is already an open request. Use /cc-tpcancel, /cc-tpaccept or /cc-tpdeny.");
            case "NoRequest" -> Text.key("controlcore.errors.teleport.no_request", "There is no such request.");
            case "NotYours" ->
                Text.key("controlcore.errors.teleport.not_yours", "A player can only do this as themselves.");
            default -> throw new IllegalArgumentException(code);
        };
        return Result.failure(Error.validation("Teleport." + code, text));
    }
}
