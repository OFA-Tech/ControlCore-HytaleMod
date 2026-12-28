package net.ofatech.controlcore.application.claims;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.PlayerSession;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.game.WorldBlocks;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** What the claim commands and the Land page both do, so they check and say the same things. */
public final class ClaimDesk {

    private static final Duration AWAY = Duration.ofDays(60);
    private static final Duration ASKED_FOR = Duration.ofSeconds(10);
    private static final int SHORT_ID = 8;

    private final ClaimService claims;
    private final PlayerDirectory directory;
    private final SessionService sessions;
    private final PlayerAdmin admin;
    private final WorldBlocks blocks;
    private final Messenger messenger;
    private final Clock clock;
    private final Log log;
    private final Map<PlayerId, Asked> asked = new ConcurrentHashMap<>();

    public ClaimDesk(
            ClaimService claims,
            PlayerDirectory directory,
            SessionService sessions,
            PlayerAdmin admin,
            WorldBlocks blocks,
            Messenger messenger,
            Clock clock,
            Log log) {
        this.claims = claims;
        this.directory = directory;
        this.sessions = sessions;
        this.admin = admin;
        this.blocks = blocks;
        this.messenger = messenger;
        this.clock = clock;
        this.log = log;
    }

    static Error onlyPlayers() {
        return Error.validation(
                "Claims.OnlyPlayers", Text.key("controlcore.errors.claims.only_players", "Only a player can do this."));
    }

    public static Error onlyAdmins() {
        return Error.forbidden(
                "Claims.OnlyAdmins", Text.key("controlcore.errors.claims.only_admins", "Only admins can do this."));
    }

    public boolean matches(Claim claim, String search, Translator tr) {
        String wanted = search.strip().toLowerCase(java.util.Locale.ROOT);
        return (claim.name() + " " + ownerName(claim.owner(), tr))
                .toLowerCase(java.util.Locale.ROOT)
                .contains(wanted);
    }

    public ClaimService claims() {
        return claims;
    }

    /**
     * Claims the chunk the player stands in. Without a name it grows the one claim of theirs that touches it, or starts
     * a new one.
     */
    public CompletableFuture<Result<String>> claimHere(
            PlayerId who, Optional<String> name, boolean server, Translator tr) {
        Optional<PlayerId> actor = Optional.of(who);
        return here(who, spot -> {
            Optional<PlayerId> owner = server ? Optional.empty() : actor;
            List<Claim> mine = claims.all(actor).stream()
                    .filter(claim ->
                            claim.owner().equals(owner) && claim.world().equals(spot.world()))
                    .toList();
            List<Claim> wanted = mine.stream()
                    .filter(claim -> name.map(claim.name()::equalsIgnoreCase).orElseGet(() -> touches(claim, spot)))
                    .toList();
            if (wanted.size() > 1) {
                return Result.failure(Error.conflict("Claims.SayWhich", text(tr, "say_which")));
            }
            Result<Claim> done = wanted.size() == 1
                    ? claims.addChunk(wanted.getFirst().id(), spot, actor)
                    : server
                            ? claims.createServer(name.orElseGet(() -> freeName(owner, actor)), spot, actor)
                            : claims.create(who, name.orElseGet(() -> freeName(owner, actor)), spot, actor);
            return done.map(claim -> tr.t(
                    claim.chunks().size() == 1 ? "controlcore.claims.claimed_one" : "controlcore.claims.claimed",
                    "name",
                    claim.name(),
                    "chunks",
                    claim.chunks().size()));
        });
    }

    /** A chunk of a claim the player may give up, as the question about it names it. */
    public record Held(String claimId, String name, ChunkSpot chunk) {

        public String blocks() {
            int x = chunk.x() * ChunkSpot.SIZE;
            int z = chunk.z() * ChunkSpot.SIZE;
            return "x " + x + ".." + (x + ChunkSpot.SIZE - 1) + ", z " + z + ".." + (z + ChunkSpot.SIZE - 1);
        }
    }

    /**
     * The chunk the player stands in, if it is of their own claim, or of a server claim for an admin. An admin takes a
     * player's claim away on its card, never by standing on it.
     */
    public CompletableFuture<Result<Held>> standingOn(PlayerId who, Translator tr) {
        Optional<PlayerId> actor = Optional.of(who);
        return here(
                who,
                spot -> claims.all(actor).stream()
                        .filter(claim -> claim.chunks().contains(spot))
                        .filter(claim -> mayGiveUp(claim, actor))
                        .findFirst()
                        .map(claim -> Result.success(new Held(claim.id(), claim.name(), spot)))
                        .orElseGet(() -> Result.failure(Error.notFound("Claims.NoneHere", text(tr, "none_here")))));
    }

    private record Asked(Held held, Instant at) {}

    /** Asks first. Confirming gives up only the chunk of the claim that was asked about. */
    public CompletableFuture<Result<String>> unclaimHere(PlayerId who, boolean confirmed, Translator tr) {
        return standingOn(who, tr)
                .thenApply(found -> found.flatMap(held -> {
                    Asked before = confirmed ? asked.remove(who) : null;
                    if (before != null
                            && before.held().equals(held)
                            && clock.now().isBefore(before.at().plus(ASKED_FOR))) {
                        return giveUp(who, held, tr);
                    }
                    asked.put(who, new Asked(held, clock.now()));
                    return Result.success(tr.t(
                            "controlcore.claims.unclaim_confirm",
                            "blocks",
                            held.blocks(),
                            "name",
                            held.name(),
                            "command",
                            "/cc-unclaim --confirm=confirm"));
                }));
    }

    private boolean mayGiveUp(Claim claim, Optional<PlayerId> actor) {
        return claim.owner().equals(actor) || claim.owner().isEmpty() && claims.mayManage(actor);
    }

    /** Gives up the chunk; with its last chunk, the claim goes. */
    public Result<String> giveUp(PlayerId who, Held held, Translator tr) {
        Optional<PlayerId> actor = Optional.of(who);
        Optional<Claim> found = claims.all(actor).stream()
                .filter(claim -> claim.id().equals(held.claimId())
                        && claim.chunks().contains(held.chunk())
                        && mayGiveUp(claim, actor))
                .findFirst();
        if (found.isEmpty()) {
            return Result.failure(Error.notFound("Claims.NoneHere", text(tr, "none_here")));
        }
        Claim claim = found.get();
        if (claim.chunks().size() == 1) {
            return claims.delete(claim.id(), actor)
                    .map(done -> tr.t("controlcore.claims.deleted", "name", claim.name()));
        }
        return claims.removeChunk(claim.id(), held.chunk(), actor)
                .map(left -> tr.t(
                        left.chunks().size() == 1 ? "controlcore.claims.given_up_one" : "controlcore.claims.given_up",
                        "name",
                        left.name(),
                        "chunks",
                        left.chunks().size()));
    }

    /** Whose land the player stands on. */
    public CompletableFuture<Result<String>> whoseHere(PlayerId who, Translator tr) {
        return here(
                who,
                spot -> Result.success(claims.at(spot, Optional.of(who))
                        .map(info -> whose(info, tr))
                        .orElseGet(() -> tr.t("controlcore.claims.nobody"))));
    }

    private String whose(ClaimInfo info, Translator tr) {
        String said = tr.t("controlcore.claims.whose", "name", info.name(), "owner", ownerName(info.owner(), tr));
        return info.openToUse() ? said + " " + tr.t("controlcore.claims.whose_open") : said;
    }

    /** Waits for no one: the answer goes to the chat if the server did not have it at once. */
    public String now(CompletableFuture<Result<String>> started, Optional<PlayerId> who, Translator tr) {
        CompletableFuture<Result<String>> work = told(started);
        if (work.isDone()) {
            return work.join().fold(text -> text, tr::error);
        }
        later(work, who, tr);
        return "";
    }

    public Result<Reply> reply(CompletableFuture<Result<String>> started, CommandContext context, Translator tr) {
        CompletableFuture<Result<String>> work = told(started);
        if (work.isDone()) {
            return work.join().map(Reply::of);
        }
        later(work, context.sender().player().map(player -> player.id()), tr);
        return Result.success(Reply.none());
    }

    /** Work that ends in an error is logged and answered, so nobody waits for nothing. */
    private CompletableFuture<Result<String>> told(CompletableFuture<Result<String>> work) {
        return work.exceptionally(error -> {
            log.error("A claim action failed", error);
            return Result.failure(Error.unavailable(
                    "Claims.Failed",
                    Text.key("controlcore.errors.claims.failed", "That did not work. The server log says why.")));
        });
    }

    private void later(CompletableFuture<Result<String>> work, Optional<PlayerId> who, Translator tr) {
        work.thenAccept(result -> {
            String text = result.fold(said -> said, tr::error);
            who.ifPresentOrElse(player -> messenger.send(player, text), () -> log.info(text));
        });
    }

    private <T> CompletableFuture<Result<T>> here(PlayerId who, Function<ChunkSpot, Result<T>> work) {
        ChangeContext.Attribution attribution = ChangeContext.current();
        return admin.spot(who)
                .thenApply(found -> ChangeContext.as(
                        attribution,
                        () -> found.map(spot -> work.apply(ChunkSpot.ofBlock(
                                        spot.world(), (int) Math.floor(spot.x()), (int) Math.floor(spot.z()))))
                                .orElseGet(() -> Result.failure(Error.unavailable(
                                        "Claims.NoPlace",
                                        Text.key(
                                                "controlcore.errors.claims.no_place",
                                                "Where you stand could not be read. Try again."))))));
    }

    private static Text text(Translator tr, String which) {
        return Text.of(tr.t("controlcore.claims." + which));
    }

    private static boolean touches(Claim claim, ChunkSpot spot) {
        return claim.chunks().stream()
                .anyMatch(chunk -> Math.abs(chunk.x() - spot.x()) + Math.abs(chunk.z() - spot.z()) <= 1);
    }

    private String freeName(Optional<PlayerId> owner, Optional<PlayerId> actor) {
        List<String> taken = claims.all(actor).stream()
                .filter(claim -> claim.owner().equals(owner))
                .map(Claim::name)
                .map(name -> name.toLowerCase(java.util.Locale.ROOT))
                .toList();
        int number = 1;
        while (taken.contains("claim-" + number)) {
            number++;
        }
        return "claim-" + number;
    }

    /**
     * The claim meant by a name or the start of an id. The player's own claims come first; an admin can name any other.
     */
    public Result<Claim> named(PlayerId who, String typed, Translator tr) {
        String wanted = typed.strip();
        List<Claim> seen = claims.all(Optional.of(who));
        List<Claim> found = seen.stream()
                .filter(claim ->
                        claim.owner().equals(Optional.of(who)) && claim.name().equalsIgnoreCase(wanted))
                .toList();
        if (found.isEmpty() && wanted.length() >= SHORT_ID) {
            found = seen.stream().filter(claim -> claim.id().startsWith(wanted)).toList();
        }
        if (found.isEmpty()) {
            found = seen.stream()
                    .filter(claim -> claim.name().equalsIgnoreCase(wanted))
                    .toList();
        }
        if (found.size() == 1) {
            return Result.success(found.getFirst());
        }
        return found.isEmpty()
                ? Result.failure(Error.notFound("Claims.Unknown", text(tr, "unknown")))
                : Result.failure(Error.conflict(
                        "Claims.Several",
                        Text.of(tr.t(
                                "controlcore.claims.several",
                                "ids",
                                found.stream().map(ClaimDesk::shortId).collect(Collectors.joining(", "))))));
    }

    public CompletableFuture<Result<String>> trust(
            PlayerId who, String claimId, String player, Optional<Trust> trust, Translator tr) {
        return directory.withPlayer(
                player,
                id -> CompletableFuture.completedFuture(claims.trust(claimId, id, trust, Optional.of(who))
                        .map(claim -> tr.t(
                                trust.map(level -> level == Trust.BUILD
                                                ? "controlcore.claims.may_build"
                                                : "controlcore.claims.may_use")
                                        .orElse("controlcore.claims.untrusted"),
                                "player",
                                directory.nameOf(id),
                                "name",
                                claim.name()))));
    }

    /** Somebody who is trusted is found on the claim itself, so the server does not have to know them. */
    public CompletableFuture<Result<String>> untrust(PlayerId who, Claim claim, String player, Translator tr) {
        String typed = player.strip();
        return claim.trusted().keySet().stream()
                .filter(id -> id.value().toString().equalsIgnoreCase(typed)
                        || directory.nameOf(id).equalsIgnoreCase(typed))
                .findFirst()
                .map(id -> CompletableFuture.completedFuture(untrust(who, claim.id(), id, tr)))
                .orElseGet(() -> trust(who, claim.id(), typed, Optional.empty(), tr));
    }

    public Result<String> untrust(PlayerId who, String claimId, PlayerId player, Translator tr) {
        return claims.trust(claimId, player, Optional.empty(), Optional.of(who))
                .map(claim ->
                        tr.t("controlcore.claims.untrusted", "player", directory.nameOf(player), "name", claim.name()));
    }

    public CompletableFuture<Result<String>> give(PlayerId who, String claimId, String player, Translator tr) {
        return directory.withPlayer(
                player,
                id -> CompletableFuture.completedFuture(claims.transfer(claimId, id, Optional.of(who))
                        .map(claim -> tr.t(
                                "controlcore.claims.given", "name", claim.name(), "player", directory.nameOf(id)))));
    }

    /** An empty number gives the player the server's normal one again. */
    public CompletableFuture<Result<String>> limit(
            PlayerId who, String player, Optional<Integer> chunks, Translator tr) {
        Optional<PlayerId> actor = Optional.of(who);
        return directory.withPlayer(
                player,
                id -> CompletableFuture.completedFuture(claims.setLimit(id, chunks, actor)
                        .map(done -> {
                            int limit = claims.limit(id, actor);
                            return tr.t(
                                    limit == 1 ? "controlcore.claims.limit_set_one" : "controlcore.claims.limit_set",
                                    "player",
                                    directory.nameOf(id),
                                    "chunks",
                                    limit);
                        })));
    }

    public String name(PlayerId player) {
        return directory.nameOf(player);
    }

    public String ownerName(Optional<PlayerId> owner, Translator tr) {
        return owner.map(directory::nameOf).orElseGet(() -> tr.t("controlcore.claims.server"));
    }

    public static String shortId(Claim claim) {
        return claim.id().substring(0, Math.min(SHORT_ID, claim.id().length()));
    }

    /** The blocks each chunk covers, because the game shows no chunk borders. */
    public static List<String> corners(Claim claim) {
        return claim.chunks().stream()
                .sorted(java.util.Comparator.comparingInt(ChunkSpot::x).thenComparingInt(ChunkSpot::z))
                .map(chunk -> {
                    int x = chunk.x() * ChunkSpot.SIZE;
                    int z = chunk.z() * ChunkSpot.SIZE;
                    return "x " + x + ".." + (x + ChunkSpot.SIZE - 1) + ", z " + z + ".." + (z + ChunkSpot.SIZE - 1);
                })
                .toList();
    }

    public String line(Claim claim, Translator tr) {
        return tr.t(
                claim.chunks().size() == 1 ? "controlcore.claims.line_one" : "controlcore.claims.line",
                "id",
                shortId(claim),
                "name",
                claim.name(),
                "owner",
                ownerName(claim.owner(), tr),
                "world",
                claim.world(),
                "chunks",
                claim.chunks().size());
    }

    public int used(PlayerId owner, Optional<PlayerId> who) {
        return claims.of(owner, who).stream()
                .mapToInt(claim -> claim.chunks().size())
                .sum();
    }

    /** What an admin should look at. Nothing is removed by itself. */
    public List<String> marks(Claim claim, Optional<PlayerId> who, Translator tr) {
        List<String> marks = new ArrayList<>();
        if (!blocks.exists(claim.world())) {
            marks.add(tr.t("controlcore.claims.world_gone"));
        }
        claim.owner().ifPresent(owner -> {
            sessions.find(owner)
                    .filter(session -> !session.online())
                    .map(PlayerSession::lastSeen)
                    .filter(seen -> Duration.between(seen, clock.now()).compareTo(AWAY) >= 0)
                    .ifPresent(seen -> marks.add(tr.t("controlcore.claims.owner_away")));
            if (used(owner, who) > claims.limit(owner, who)) {
                marks.add(tr.t("controlcore.claims.over_limit"));
            }
        });
        boolean doubled = claims.all(who).stream()
                .anyMatch(other -> !other.id().equals(claim.id())
                        && other.world().equals(claim.world())
                        && other.chunks().stream().anyMatch(claim.chunks()::contains));
        if (doubled) {
            marks.add(tr.t("controlcore.claims.chunk_twice"));
        }
        return marks;
    }
}
