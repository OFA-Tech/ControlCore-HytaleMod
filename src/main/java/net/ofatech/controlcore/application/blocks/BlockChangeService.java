package net.ofatech.controlcore.application.blocks;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import net.ofatech.controlcore.api.BlockBreak;
import net.ofatech.controlcore.api.BlockGuard;
import net.ofatech.controlcore.application.claims.ClaimService;
import net.ofatech.controlcore.application.hub.ModCode;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.domain.event.BlockChanged;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.block.BlockActor;
import net.ofatech.controlcore.domain.model.block.BlockChange;
import net.ofatech.controlcore.domain.model.block.BlockDrop;
import net.ofatech.controlcore.domain.model.block.BlockSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks.Standing;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** Answers whether a mod may change a block, and changes it. Holds no lock, because other mods are asked. */
public final class BlockChangeService {

    private record Asked(String modId, BlockGuard guard, ModCode code) {}

    /** Only touched by the thread of its world. */
    private static final class Used {

        private long tick = Long.MIN_VALUE;
        private int all;
        private final Map<String, Integer> shares = new HashMap<>();
    }

    private final WorldBlocks blocks;
    private final BlockSettings settings;
    private final ClaimService claims;
    private final CurrentChange current;
    private final Players players;
    private final ModNames modNames;
    private final EventPublisher publisher;
    private final Log log;
    private final List<Asked> guards = new CopyOnWriteArrayList<>();
    private final Map<String, Used> used = new ConcurrentHashMap<>();

    public BlockChangeService(
            WorldBlocks blocks,
            BlockSettings settings,
            ClaimService claims,
            CurrentChange current,
            Players players,
            ModNames modNames,
            EventPublisher publisher,
            Log log) {
        this.blocks = blocks;
        this.settings = settings;
        this.claims = claims;
        this.current = current;
        this.players = players;
        this.modNames = modNames;
        this.publisher = publisher;
        this.log = log;
    }

    public Subscription guard(String modId, BlockGuard guard) {
        Guard.notBlank(modId, "modId");
        Guard.notNull(guard, "guard");
        Asked asked = new Asked(modId, guard, new ModCode("The block guard", modId, modNames, log));
        guards.add(asked);
        return () -> guards.removeIf(other -> other == asked);
    }

    public Result<BlockBreak> prepareBreak(BlockActor actor, BlockSpot at) {
        Optional<Error> impossible = impossible(actor, at);
        if (impossible.isPresent()) {
            return Result.failure(impossible.get());
        }
        Optional<Standing> found = blocks.at(at);
        if (found.isEmpty()) {
            return Result.failure(nothing());
        }
        Standing block = found.get();
        if (block.hasContent() && actor.kind() != BlockActor.Kind.PLAYER) {
            return Result.failure(Error.conflict(
                    "Blocks.HasContent",
                    Text.key("controlcore.errors.blocks.has_content", "Something may be stored in this block.")));
        }
        BlockChange change = new BlockChange(BlockChange.Kind.BREAK, actor, block.origin(), block.id(), block.cells());
        Optional<Error> refused =
                refused(change, block.rotation(), () -> blocks.at(at).equals(found));
        return refused.<Result<BlockBreak>>map(Result::failure)
                .orElseGet(() -> Result.success(new Prepared(change, block, blocks.roll(block))));
    }

    public Result<Void> place(BlockActor actor, BlockSpot at, String blockId, int rotation) {
        Guard.notBlank(blockId, "blockId");
        Optional<Error> impossible = impossible(actor, at);
        if (impossible.isPresent()) {
            return Result.failure(impossible.get());
        }
        Optional<Set<BlockSpot>> cells = blocks.cells(at, blockId, rotation);
        if (cells.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Blocks.UnknownBlock",
                    Text.key("controlcore.errors.blocks.unknown_block", "There is no block {block} like that.")
                            .with("block", blockId)));
        }
        if (!blocks.isFree(at, blockId, rotation)) {
            return Result.failure(Error.conflict(
                    "Blocks.NoRoom", Text.key("controlcore.errors.blocks.no_room", "There is no room for the block.")));
        }
        BlockChange change = new BlockChange(BlockChange.Kind.PLACE, actor, at, blockId, cells.get());
        Optional<Error> refused = refused(change, rotation, () -> blocks.isFree(at, blockId, rotation));
        if (refused.isPresent()) {
            return Result.failure(refused.get());
        }
        return make(change, () -> blocks.place(at, blockId, rotation)) ? Result.success() : Result.failure(changed());
    }

    public Result<Void> ask(BlockActor actor, BlockSpot at, BlockChange.Kind kind) {
        Guard.notNull(kind, "kind");
        if (kind == BlockChange.Kind.BREAK) {
            return prepareBreak(actor, at).map(prepared -> null);
        }
        Optional<Error> impossible = impossible(actor, at);
        if (impossible.isPresent()) {
            return Result.failure(impossible.get());
        }
        Optional<Standing> before = blocks.at(at);
        return refused(
                        new BlockChange(kind, actor, at, "", Set.of(at)),
                        0,
                        () -> blocks.at(at).equals(before))
                .<Result<Void>>map(Result::failure)
                .orElseGet(Result::success);
    }

    /** The call itself: nothing here asks anybody. */
    private Optional<Error> impossible(BlockActor actor, BlockSpot at) {
        Guard.notNull(actor, "actor");
        Guard.notNull(at, "at");
        if (current.get().isPresent()) {
            return Optional.of(Error.conflict(
                    "Blocks.Nested",
                    Text.key(
                            "controlcore.errors.blocks.nested",
                            "Another block change is being decided. Ask again when it is done.")));
        }
        if (!blocks.isOnThread(at.world())) {
            return Optional.of(Error.validation(
                    "Blocks.WrongThread",
                    Text.key(
                            "controlcore.errors.blocks.wrong_thread",
                            "Blocks can only be changed on the thread of their world, outside its tick systems.")));
        }
        if (!blocks.isLoaded(at)) {
            return Optional.of(Error.conflict(
                    "Blocks.NotLoaded",
                    Text.key("controlcore.errors.blocks.not_loaded", "This part of the world isn't loaded.")));
        }
        if (actor.kind() != BlockActor.Kind.NATURE && actor.player().isEmpty()) {
            return Optional.of(Error.forbidden(
                    "Blocks.NoOwner", Text.key("controlcore.errors.blocks.no_owner", "This machine has no owner.")));
        }
        return Optional.empty();
    }

    private Optional<Error> refused(BlockChange change, int rotation, BooleanSupplier unchanged) {
        BlockActor actor = change.actor();
        if (actor.kind() == BlockActor.Kind.MACHINE && !settings.machines()
                || actor.kind() == BlockActor.Kind.NATURE && !settings.nature()) {
            return Optional.of(Error.forbidden(
                    "Blocks.TurnedOff",
                    Text.key("controlcore.errors.blocks.turned_off", "An admin has turned this off.")));
        }
        if (!countIn(change)) {
            return Optional.of(Error.unavailable(
                    "Blocks.Busy",
                    Text.key("controlcore.errors.blocks.busy", "Too many block changes at once. Trying again soon.")));
        }
        return refusedByLand(change)
                .or(() -> refusedByMods(change, rotation))
                .or(() -> unchanged.getAsBoolean() ? Optional.empty() : Optional.of(changed()))
                // Land can be claimed while other mods are asked.
                .or(() -> refusedByLand(change));
    }

    private boolean countIn(BlockChange change) {
        String world = change.at().world();
        if (!used.containsKey(world)) {
            // Worlds such as dungeon copies come and go. A new one is the moment to drop those that left.
            used.keySet().removeIf(name -> !blocks.exists(name));
        }
        Used now = used.computeIfAbsent(world, name -> new Used());
        long tick = blocks.tick(world);
        if (now.tick != tick) {
            now.tick = tick;
            now.all = 0;
            now.shares.clear();
        }
        BlockActor actor = change.actor();
        String owner = actor.player().map(PlayerId::toString).orElse("nature of " + actor.modId());
        if (now.all >= settings.perTick() || now.shares.getOrDefault(owner, 0) >= settings.perOwner()) {
            return false;
        }
        now.all++;
        now.shares.merge(owner, 1, Integer::sum);
        return true;
    }

    private Optional<Error> refusedByLand(BlockChange change) {
        if (!claims.readable()) {
            return Optional.of(
                    Error.unavailable(
                            "Blocks.ClaimsUnreadable",
                            Text.key(
                                    "controlcore.errors.blocks.claims_unreadable",
                                    "The land claims could not be read. Nothing is changed until an admin decides what to do.")));
        }
        BlockActor actor = change.actor();
        if (actor.kind() != BlockActor.Kind.NATURE || !settings.natureInClaims()) {
            Optional<Claim> claim = change.cells().stream()
                    .map(BlockSpot::chunk)
                    .distinct()
                    .flatMap(chunk -> (actor.kind() == BlockActor.Kind.MACHINE
                                    ? claims.refusingWithoutAdminMode(actor.player(), chunk, Trust.BUILD)
                                    : claims.refusing(actor.player(), chunk, Trust.BUILD))
                            .stream())
                    .findFirst();
            if (claim.isPresent()) {
                return Optional.of(Error.forbidden(
                        "Blocks.Claimed",
                        Text.key("controlcore.errors.blocks.claimed", "This land belongs to the claim {name}.")
                                .with("name", claim.get().name())));
            }
        }
        return actor.player().isEmpty() || isHere(change) || mayWorkAlone(change)
                ? Optional.empty()
                : Optional.of(Error.forbidden(
                        "Blocks.OwnerAway", Text.key("controlcore.errors.blocks.owner_away", "Its owner is away.")));
    }

    // The game can only ask other mods in the name of a player who is in the same world.
    private boolean isHere(BlockChange change) {
        PlayerId player = change.actor().player().get();
        return players.find(player).isPresent()
                && blocks.isHere(player, change.at().world());
    }

    private boolean mayWorkAlone(BlockChange change) {
        if (change.actor().kind() != BlockActor.Kind.MACHINE) {
            return false;
        }
        PlayerId owner = change.actor().player().get();
        return switch (settings.absent()) {
            case BlockSettings.EVERYWHERE -> true;
            case BlockSettings.OWN_CLAIMS -> change.cells().stream().allMatch(cell -> claims.owns(owner, cell.chunk()));
            default -> false;
        };
    }

    private Optional<Error> refusedByMods(BlockChange change, int rotation) {
        return current.during(change, () -> {
            for (Asked asked : guards) {
                if (!asked.code()
                        .ask("mayChange", () -> asked.guard().mayChange(change))
                        .orElse(false)) {
                    return Optional.of(Error.forbidden(
                            "Blocks.Refused",
                            Text.key("controlcore.errors.blocks.refused_by", "{mod} doesn't allow it.")
                                    .with("mod", modNames.of(asked.modId()).fallbackText())));
                }
            }
            return othersAllow(change, rotation)
                    ? Optional.empty()
                    : Optional.of(Error.forbidden(
                            "Blocks.Refused",
                            Text.key(
                                    "controlcore.errors.blocks.refused",
                                    "The world or another mod doesn't allow it.")));
        });
    }

    private boolean othersAllow(BlockChange change, int rotation) {
        try {
            return blocks.othersAllow(change, rotation, change.actor().player().filter(player -> isHere(change)));
        } catch (Throwable e) {
            log.error("Could not ask other mods about a block; refused", e);
            Failures.throwIfFatal(e);
            return false;
        }
    }

    private boolean make(BlockChange change, BooleanSupplier work) {
        boolean done = current.during(change, work::getAsBoolean);
        if (done) {
            publisher.publish(new BlockChanged(change));
        }
        return done;
    }

    private static Error nothing() {
        return Error.notFound("Blocks.Nothing", Text.key("controlcore.errors.blocks.nothing", "There is no block."));
    }

    private static Error changed() {
        return Error.conflict(
                "Blocks.Changed", Text.key("controlcore.errors.blocks.changed", "The block has changed meanwhile."));
    }

    private final class Prepared implements BlockBreak {

        private final BlockChange change;
        private final Standing block;
        private final List<BlockDrop> drops;
        private final long tick;
        private boolean used;

        Prepared(BlockChange change, Standing block, List<BlockDrop> drops) {
            this.change = change;
            this.block = block;
            this.drops = List.copyOf(drops);
            this.tick = blocks.tick(change.at().world());
        }

        @Override
        public List<BlockDrop> preview() {
            return drops;
        }

        @Override
        public Result<List<BlockDrop>> finish() {
            Optional<Error> impossible = impossible(change.actor(), change.at());
            if (impossible.isPresent()) {
                return Result.failure(impossible.get());
            }
            boolean valid = !used
                    && tick == blocks.tick(change.at().world())
                    && blocks.at(change.at()).equals(Optional.of(block));
            used = true;
            return valid && make(change, () -> blocks.remove(block))
                    ? Result.success(drops)
                    : Result.failure(changed());
        }
    }
}
