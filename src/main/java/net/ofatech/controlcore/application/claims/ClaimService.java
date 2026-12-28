package net.ofatech.controlcore.application.claims;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import net.ofatech.controlcore.api.ClaimFriends;
import net.ofatech.controlcore.api.ClaimsApi.Problem;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.links.LinksService;
import net.ofatech.controlcore.application.players.PlayerActService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.event.ClaimChanged;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.claim.ChunkSpot;
import net.ofatech.controlcore.domain.model.claim.Claim;
import net.ofatech.controlcore.domain.model.claim.ClaimInfo;
import net.ofatech.controlcore.domain.model.claim.Trust;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ClaimFile;
import net.ofatech.controlcore.domain.ports.config.ClaimFile.Land;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveFiles.Stored;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Who owns which land. {@code who} is the player a change or a question is for, and empty for a mod with full rights.
 * Other mods ({@link ClaimFriends} and listeners) are only called outside the lock.
 */
public final class ClaimService {

    // Raising it must also make the old copy readable, or a damaged file would leave land unprotected.
    private static final int VERSION = 1;
    private static final String LIMIT = "limit/";
    private static final String ADMIN_MODE = "admin-mode/";
    private static final String FILE = "file";
    private static final String ON = "on";
    private static final String OFF = "off";

    private record Step<T>(Land land, String target, String before, String after, T value) {}

    private static final Duration RETRY = Duration.ofSeconds(10);
    private static final int COPIES_KEPT = 10;

    private final ClaimFile file;
    private final SavesService saves;
    private final SaveFiles files;
    private final SaveText saveText;
    private final ClaimSettings settings;
    private final SettingPermissionPolicy policy;
    private final PlayerDirectory directory;
    private final LinksService links;
    private final PlayerActService acts;
    private final ChangeRecorder history;
    private final EventPublisher publisher;
    private final Clock clock;
    private final Log log;
    private final Set<PlayerId> adminMode = ConcurrentHashMap.newKeySet();

    private volatile ClaimsState state;
    // Set while a file could not be opened, so it is read again. A damaged file is not tried again.
    private volatile Instant retryAt;

    public ClaimService(
            ClaimFile file,
            SavesService saves,
            SaveFiles files,
            SaveText saveText,
            ClaimSettings settings,
            SettingPermissionPolicy policy,
            PlayerDirectory directory,
            LinksService links,
            PlayerActService acts,
            ChangeRecorder history,
            EventPublisher publisher,
            Clock clock,
            Log log) {
        this.acts = acts;
        this.file = file;
        this.saves = saves;
        this.files = files;
        this.saveText = saveText;
        this.settings = settings;
        this.policy = policy;
        this.directory = directory;
        this.links = links;
        this.history = history;
        this.publisher = publisher;
        this.clock = clock;
        this.log = log;
    }

    public List<Claim> all(Optional<PlayerId> who) {
        return visible(List.copyOf(state().claims().values()), who);
    }

    public List<Claim> of(PlayerId owner, Optional<PlayerId> who) {
        return visible(state().of(owner), who);
    }

    private List<Claim> visible(List<Claim> claims, Optional<PlayerId> who) {
        return mayManage(who)
                ? claims
                : claims.stream().filter(claim -> involved(claim, who.get())).toList();
    }

    public Optional<Claim> find(String claimId, Optional<PlayerId> who) {
        return Optional.ofNullable(state().claims().get(claimId)).filter(claim -> maySee(claim, who));
    }

    public Optional<ClaimInfo> at(ChunkSpot spot, Optional<PlayerId> who) {
        return protecting(spot).map(claim -> ClaimInfo.of(claim, maySee(claim, who)));
    }

    /** The claim that counts here: claims of players do not while they are turned off. */
    private Optional<Claim> protecting(ChunkSpot spot) {
        return Optional.ofNullable(state().chunks().get(spot))
                .filter(claim -> claim.owner().isEmpty() || settings.playerClaims());
    }

    public boolean may(PlayerId player, ChunkSpot spot, Trust needed, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return mayAskAbout(player, who)
                && refusing(Optional.of(player), spot, needed).isEmpty();
    }

    /** {@link #may} to use, as if a mod had stopped the player from using land through trust, whether it did or not. */
    public boolean mayUseWithoutTrust(PlayerId player, ChunkSpot spot, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return mayAskAbout(player, who)
                && protecting(spot)
                        .filter(claim -> !lets(claim, player, Trust.USE, Asking.WITHOUT_TRUST)
                                .yes())
                        .isEmpty();
    }

    /** {@link #may} to build, with the player's admin mode left out. */
    public boolean mayBuildWithoutAdminMode(PlayerId player, ChunkSpot spot, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return mayAskAbout(player, who)
                && refusingWithoutAdminMode(Optional.of(player), spot, Trust.BUILD)
                        .isEmpty();
    }

    /**
     * {@link #refusing} for what a machine does: admin mode never widens what a machine reaches, and a player a mod
     * stopped does not stop their machine.
     */
    public Optional<Claim> refusingWithoutAdminMode(Optional<PlayerId> player, ChunkSpot spot, Trust needed) {
        return protecting(spot)
                .filter(claim -> player.isEmpty()
                        || !lets(claim, player.get(), needed, Asking.MACHINE).yes());
    }

    /** The claim that does not let this happen. {@code player} is empty when nobody caused it. */
    public Optional<Claim> refusing(Optional<PlayerId> player, ChunkSpot spot, Trust needed) {
        return refusal(player, spot, needed).map(Refusal::claim);
    }

    /** {@link #refusing}, and the mod that stopped the player if that is why trust did not count. */
    public Optional<Refusal> refusal(Optional<PlayerId> player, ChunkSpot spot, Trust needed) {
        return protecting(spot).flatMap(claim -> {
            if (player.isEmpty()) {
                return Optional.of(new Refusal(claim, Optional.empty()));
            }
            Let let = lets(claim, player.get(), needed, Asking.PLAYER);
            return let.yes() ? Optional.empty() : Optional.of(new Refusal(claim, let.stop()));
        });
    }

    public record Refusal(Claim claim, Optional<PlayerActService.Stop> stop) {}

    /** Whether this chunk is in a claim of this player that counts now. */
    public boolean owns(PlayerId player, ChunkSpot spot) {
        return protecting(spot).filter(claim -> isOwner(claim, player)).isPresent();
    }

    /** False while neither the file nor its copy could be read, so nobody knows whose land is whose. */
    public boolean readable() {
        return !state().problem().equals(Optional.of(Problem.NOTHING_READABLE));
    }

    /** Who is asking: a player by hand, a machine for a player, or a question about land without any trust. */
    private enum Asking {
        PLAYER,
        MACHINE,
        WITHOUT_TRUST
    }

    private record Let(boolean yes, Optional<PlayerActService.Stop> stop) {
        static final Let YES = new Let(true, Optional.empty());
        static final Let NO = new Let(false, Optional.empty());
    }

    private Let lets(Claim claim, PlayerId player, Trust needed, Asking asking) {
        if (needed == Trust.USE && claim.openToUse()
                || isOwner(claim, player)
                || asking != Asking.MACHINE && adminMode.contains(player) && policy.isAdmin(player)) {
            return Let.YES;
        }
        if (asking == Asking.WITHOUT_TRUST || !trusted(claim, player, needed)) {
            return Let.NO;
        }
        if (asking == Asking.MACHINE) {
            return Let.YES;
        }
        // Asked last and outside the lock, so land nobody trusts the player on never costs a call to a mod.
        return acts.stopping(player, PlayerAct.CLAIM_TRUST)
                .map(stop -> new Let(false, Optional.of(stop)))
                .orElse(Let.YES);
    }

    private boolean trusted(Claim claim, PlayerId player, Trust needed) {
        return enough(claim.trusted().get(player), needed)
                || claim.owner().isPresent()
                        && links
                                .askAll(
                                        ClaimFriends.class,
                                        friends -> friends.trust(claim.owner().get(), player))
                                .values()
                                .stream()
                                .anyMatch(trust -> enough(trust.orElse(null), needed));
    }

    private static boolean enough(Trust trust, Trust needed) {
        return trust != null && trust.compareTo(needed) >= 0;
    }

    private static boolean isOwner(Claim claim, PlayerId player) {
        return claim.owner().equals(Optional.of(player));
    }

    private static boolean involved(Claim claim, PlayerId player) {
        return isOwner(claim, player) || claim.trusted().containsKey(player);
    }

    private boolean maySee(Claim claim, Optional<PlayerId> who) {
        return mayManage(who) || involved(claim, who.get());
    }

    private boolean mayAskAbout(PlayerId player, Optional<PlayerId> who) {
        return who.equals(Optional.of(player)) || mayManage(who);
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public Result<Claim> create(PlayerId owner, String name, ChunkSpot first, Optional<PlayerId> who) {
        Guard.notNull(owner, "owner");
        return !mayAskAbout(owner, who) ? forbidden() : create(Optional.of(owner), name, first);
    }

    public Result<Claim> createServer(String name, ChunkSpot first, Optional<PlayerId> who) {
        return !mayManage(who) ? forbidden() : create(Optional.empty(), name, first);
    }

    private Result<Claim> create(Optional<PlayerId> owner, String name, ChunkSpot first) {
        Guard.notNull(first, "first");
        return change(now -> {
            Optional<Error> refused = badName(name)
                    .or(() -> owner.flatMap(player -> noRoom(now, player, first.world(), true)))
                    .or(() -> taken(now, first));
            if (refused.isPresent()) {
                return Result.failure(refused.get());
            }
            Claim claim = Claim.of(UUID.randomUUID().toString(), name, owner, first, clock.now());
            return Result.success(step(now, Optional.empty(), claim));
        });
    }

    public Result<Claim> addChunk(String claimId, ChunkSpot chunk, Optional<PlayerId> who) {
        Guard.notNull(chunk, "chunk");
        return edit(claimId, who, (now, claim) -> {
            if (!chunk.world().equals(claim.world())) {
                return Result.failure(Error.validation(
                        "Claims.OtherWorld",
                        Text.key("controlcore.errors.claims.other_world", "A claim can't be in two worlds.")));
            }
            if (claim.chunks().contains(chunk)) {
                return Result.success(claim);
            }
            Optional<Error> refused = claim.owner()
                    .flatMap(player -> noRoom(now, player, chunk.world(), false))
                    .or(() -> taken(now, chunk));
            return refused.isPresent() ? Result.failure(refused.get()) : Result.success(claim.with(chunk));
        });
    }

    public Result<Claim> removeChunk(String claimId, ChunkSpot chunk, Optional<PlayerId> who) {
        Guard.notNull(chunk, "chunk");
        return edit(
                claimId,
                who,
                (now, claim) -> claim.chunks().equals(Set.of(chunk))
                        ? Result.failure(Error.validation(
                                "Claims.LastChunk",
                                Text.key(
                                        "controlcore.errors.claims.last_chunk",
                                        "This is the claim's last chunk. Delete the claim instead.")))
                        : Result.success(claim.without(chunk)));
    }

    public Result<Claim> rename(String claimId, String name, Optional<PlayerId> who) {
        return edit(
                claimId,
                who,
                (now, claim) -> badName(name)
                        .<Result<Claim>>map(Result::failure)
                        .orElseGet(() -> Result.success(claim.named(name))));
    }

    public Result<Claim> trust(String claimId, PlayerId player, Optional<Trust> trust, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return edit(claimId, who, (now, claim) -> {
            if (isOwner(claim, player)) {
                return Result.success(claim);
            }
            if (trust.isPresent()
                    && !claim.trusted().containsKey(player)
                    && claim.trusted().size() >= settings.trusted()) {
                return Result.failure(Error.conflict(
                        "Claims.TooManyTrusted",
                        Text.key(
                                        "controlcore.errors.claims.too_many_trusted",
                                        "This claim already trusts {max} players.")
                                .with("max", settings.trusted())));
            }
            return Result.success(claim.trusting(player, trust));
        });
    }

    public Result<Claim> setOpenToUse(String claimId, boolean open, Optional<PlayerId> who) {
        return edit(claimId, who, (now, claim) -> Result.success(claim.open(open)));
    }

    public Result<Claim> transfer(String claimId, PlayerId newOwner, Optional<PlayerId> who) {
        Guard.notNull(newOwner, "newOwner");
        return edit(claimId, who, (now, claim) -> {
            if (!mayManage(who)) {
                return forbidden();
            }
            return Result.success(claim.ownedBy(Optional.of(newOwner)));
        });
    }

    public Result<Void> delete(String claimId, Optional<PlayerId> who) {
        return change(now -> owned(now, claimId, who).map(claim -> {
            keepBefore(now, claim.owner(), who);
            return deleted(now, claim);
        }));
    }

    public int limit(PlayerId player, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        return mayAskAbout(player, who) ? limit(state(), player) : 0;
    }

    private int limit(ClaimsState now, PlayerId player) {
        Integer own = now.limits().get(player);
        return own != null ? own : settings.chunks();
    }

    /** Empty gives the player the server's normal number again. */
    public Result<Void> setLimit(PlayerId player, Optional<Integer> chunks, Optional<PlayerId> who) {
        Guard.notNull(player, "player");
        if (!mayManage(who)) {
            return forbidden();
        }
        if (chunks.isPresent() && chunks.get() < 0) {
            return Result.failure(Error.validation(
                    "Claims.BadLimit", Text.key("controlcore.errors.claims.bad_limit", "Write 0 or more.")));
        }
        return change(now -> {
            if (chunks.orElse(settings.chunks()) < limit(now, player)) {
                keepBefore(now, Optional.of(player), who);
            }
            return Result.success(new Step<>(
                    now.withLimit(player, chunks),
                    LIMIT + player,
                    Optional.ofNullable(now.limits().get(player))
                            .map(String::valueOf)
                            .orElse(""),
                    chunks.map(String::valueOf).orElse(""),
                    null));
        });
    }

    public Result<Void> setAdminMode(PlayerId admin, boolean on, Optional<PlayerId> who) {
        Guard.notNull(admin, "admin");
        if (who.isPresent() && !who.get().equals(admin) || !policy.isAdmin(admin)) {
            return forbidden();
        }
        return HeldChanges.during(() -> {
            synchronized (this) {
                if (on ? adminMode.add(admin) : adminMode.remove(admin)) {
                    history.record(Kind.CLAIM, ADMIN_MODE + admin, on ? OFF : ON, on ? ON : OFF, false);
                }
            }
            return Result.success();
        });
    }

    public boolean adminMode(PlayerId admin) {
        return adminMode.contains(admin);
    }

    void joined(PlayerId player) {
        adminMode.remove(player);
    }

    public Optional<Problem> problem() {
        return state().problem();
    }

    public Result<Void> acceptWhatIsLeft(Optional<PlayerId> who) {
        return !mayManage(who) ? forbidden() : HeldChanges.during(this::acceptNow);
    }

    private synchronized Result<Void> acceptNow() {
        if (retryAt != null) {
            retryAt = Instant.MIN;
        }
        ClaimsState now = state();
        // Going on without a file that is only locked would replace a good one.
        if (retryAt != null) {
            return Result.failure(unreadable());
        }
        if (now.problem().isEmpty()) {
            return Result.success();
        }
        Save save = save();
        // Good JSON that is no list of claims is still in its place. Any other damaged file was moved away already.
        if ((save.state() == Save.State.CURRENT || save.state() == Save.State.UPGRADED)
                && files.moveAside(file.path()).isEmpty()) {
            return Result.failure(unreadable());
        }
        Result<Void> saved = save.write(file.write(now.land()));
        if (saved.isFailure()) {
            return saved;
        }
        if (now.problem().get() == Problem.NOTHING_READABLE
                && !(files.read(copy()) instanceof Stored.Content content
                        && content.text().isBlank())) {
            files.moveAside(copy());
        }
        keepCopy(now.land());
        state = ClaimsState.of(now.land(), Optional.empty());
        history.record(Kind.CLAIM, FILE, now.problem().get().name(), "", false);
        return Result.success();
    }

    /** Undoes one entry of History. */
    public Result<Void> rollback(String target, String before, Optional<PlayerId> who) {
        if (!mayManage(who)) {
            return forbidden();
        }
        if (target.equals(FILE)) {
            return Result.failure(Error.conflict(
                    "Claims.NoRollback",
                    Text.key("controlcore.errors.claims.no_rollback", "This can't be rolled back.")));
        }
        if (target.startsWith(LIMIT)) {
            return setLimit(
                    player(target, LIMIT),
                    before.isEmpty() ? Optional.empty() : Optional.of(Integer.valueOf(before)),
                    who);
        }
        if (target.startsWith(ADMIN_MODE)) {
            return setAdminMode(player(target, ADMIN_MODE), before.equals(ON), who);
        }
        return before.isEmpty() ? delete(target, who) : restore(file.readClaim(before), who);
    }

    private Result<Void> restore(Claim claim, Optional<PlayerId> who) {
        Result<Claim> restored = change(now -> {
            for (ChunkSpot chunk : claim.chunks()) {
                Claim there = now.chunks().get(chunk);
                if (there != null && !there.id().equals(claim.id())) {
                    return Result.failure(taken());
                }
            }
            Optional<Claim> current = Optional.ofNullable(now.claims().get(claim.id()));
            current.ifPresent(had -> keepIfTaken(now, had, claim, who));
            return Result.success(step(now, current, claim));
        });
        return restored.isFailure() ? Result.failure(restored.error()) : Result.success();
    }

    public String what(String target, Translator tr) {
        if (target.equals(FILE)) {
            return tr.t("controlcore.history.what.claim_file");
        }
        if (target.startsWith(LIMIT)) {
            return tr.t("controlcore.history.what.claim_limit", "player", directory.nameOf(player(target, LIMIT)));
        }
        if (target.startsWith(ADMIN_MODE)) {
            return tr.t("controlcore.history.what.claim_admin", "player", directory.nameOf(player(target, ADMIN_MODE)));
        }
        Claim claim = state().claims().get(target);
        return tr.t("controlcore.history.what.claim", "name", claim == null ? target : claim.name());
    }

    public String shown(String target, String value, Translator tr) {
        if (target.equals(FILE)) {
            return tr.t(
                    value.isEmpty()
                            ? "controlcore.history.value.claims_accepted"
                            : "controlcore.history.value.claims_unreadable");
        }
        if (target.startsWith(LIMIT)) {
            return value.isEmpty() ? tr.t("controlcore.history.value.claim_limit_default") : value;
        }
        if (target.startsWith(ADMIN_MODE)) {
            return tr.t(value.equals(ON) ? "controlcore.history.value.on" : "controlcore.history.value.off");
        }
        if (value.isEmpty()) {
            return tr.t("controlcore.history.value.no_claim");
        }
        Claim claim = file.readClaim(value);
        return tr.t(
                claim.chunks().size() == 1 ? "controlcore.history.value.claim_one" : "controlcore.history.value.claim",
                "name",
                claim.name(),
                "owner",
                claim.owner().map(directory::nameOf).orElseGet(() -> tr.t("controlcore.claims.server")),
                "chunks",
                claim.chunks().size(),
                "trusted",
                claim.trusted().size(),
                "open",
                tr.t(claim.openToUse() ? "controlcore.history.value.on" : "controlcore.history.value.off"));
    }

    private static PlayerId player(String target, String prefix) {
        return PlayerId.of(UUID.fromString(target.substring(prefix.length())));
    }

    @FunctionalInterface
    private interface Edit {
        Result<Claim> apply(ClaimsState now, Claim claim);
    }

    private Result<Claim> edit(String claimId, Optional<PlayerId> who, Edit edit) {
        return change(now -> owned(now, claimId, who)
                .flatMap(claim -> edit.apply(now, claim).map(next -> {
                    keepIfTaken(now, claim, next, who);
                    return step(now, Optional.of(claim), next);
                })));
    }

    private Result<Claim> owned(ClaimsState now, String claimId, Optional<PlayerId> who) {
        Claim claim = now.claims().get(Guard.notNull(claimId, "claimId"));
        if (claim == null || !maySee(claim, who)) {
            return Result.failure(Error.notFound(
                    "Claims.Unknown", Text.key("controlcore.errors.claims.unknown", "There is no such claim.")));
        }
        return mayManage(who) || isOwner(claim, who.get()) ? Result.success(claim) : forbidden();
    }

    private Step<Claim> step(ClaimsState now, Optional<Claim> before, Claim after) {
        return new Step<>(
                now.with(after), after.id(), before.map(file::writeClaim).orElse(""), file.writeClaim(after), after);
    }

    private Step<Void> deleted(ClaimsState now, Claim claim) {
        return new Step<>(now.without(claim.id()), claim.id(), file.writeClaim(claim), "", null);
    }

    private <T> Result<T> change(Function<ClaimsState, Result<Step<T>>> work) {
        return HeldChanges.during(() -> changeNow(work));
    }

    private synchronized <T> Result<T> changeNow(Function<ClaimsState, Result<Step<T>>> work) {
        ClaimsState now = state();
        if (now.problem().isPresent()) {
            return Result.failure(unreadable());
        }
        Result<Step<T>> planned = work.apply(now);
        if (planned.isFailure()) {
            return Result.failure(planned.error());
        }
        Step<T> step = planned.value();
        if (!step.before().equals(step.after())) {
            Result<Void> saved = save().write(file.write(step.land()));
            if (saved.isFailure()) {
                return Result.failure(saved.error());
            }
            keepCopy(step.land());
            state = ClaimsState.of(step.land(), Optional.empty());
            history.record(Kind.CLAIM, step.target(), step.before(), step.after(), false);
            if (!step.target().startsWith(LIMIT)) {
                HeldChanges.send(() -> publisher.publish(new ClaimChanged(step.target())));
            }
        }
        return Result.success(step.value());
    }

    private Optional<Error> noRoom(ClaimsState now, PlayerId owner, String world, boolean another) {
        if (!settings.playerClaims()) {
            return Optional.of(Error.unavailable(
                    "Claims.Off",
                    Text.key("controlcore.errors.claims.off", "Player claims are turned off on this server.")));
        }
        if (settings.closed(world)) {
            return Optional.of(Error.validation(
                    "Claims.WorldClosed",
                    Text.key("controlcore.errors.claims.world_closed", "Players can't claim land in this world.")));
        }
        List<Claim> mine = now.of(owner);
        if (another && mine.size() >= settings.claims()) {
            return Optional.of(Error.conflict(
                    "Claims.ClaimLimit",
                    Text.key("controlcore.errors.claims.claim_limit", "No more claims: the limit is {limit}.")
                            .with("limit", settings.claims())));
        }
        int limit = limit(now, owner);
        if (mine.stream().mapToInt(claim -> claim.chunks().size()).sum() >= limit) {
            return Optional.of(Error.conflict(
                    "Claims.ChunkLimit",
                    (limit == 1
                                    ? Text.key(
                                            "controlcore.errors.claims.chunk_limit_one",
                                            "No more land: the limit is {limit} chunk.")
                                    : Text.key(
                                            "controlcore.errors.claims.chunk_limit",
                                            "No more land: the limit is {limit} chunks."))
                            .with("limit", limit)));
        }
        return Optional.empty();
    }

    private static Optional<Error> taken(ClaimsState now, ChunkSpot chunk) {
        return now.chunks().containsKey(chunk) ? Optional.of(taken()) : Optional.empty();
    }

    private static Error taken() {
        return Error.conflict(
                "Claims.Taken", Text.key("controlcore.errors.claims.taken", "This land already belongs to a claim."));
    }

    private static Optional<Error> badName(String name) {
        return Claim.validName(name) && Names.plain(name)
                ? Optional.empty()
                : Optional.of(Error.validation(
                        "Claims.BadName",
                        Text.key(
                                        "controlcore.errors.claims.bad_name",
                                        "A claim's name needs 1 to {max} letters, with no line breaks or hidden characters.")
                                .with("max", Claim.MAX_NAME)));
    }

    private Error unreadable() {
        return Error.unavailable(
                "Claims.Unreadable",
                Text.key(
                                "controlcore.errors.claims.unreadable",
                                "{file} could not be read, so claims can't be changed until an admin decides what to do.")
                        .with("file", file.path().getFileName().toString()));
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Claims.Forbidden",
                Text.key("controlcore.errors.claims.forbidden", "You aren't allowed to change this claim.")));
    }

    private ClaimsState state() {
        ClaimsState now = state;
        return now != null && !dueAgain() ? now : HeldChanges.during(this::load);
    }

    private boolean dueAgain() {
        Instant again = retryAt;
        return again != null && !clock.now().isBefore(again);
    }

    private synchronized ClaimsState load() {
        if (state == null || dueAgain()) {
            ClaimsState before = state;
            state = read();
            if (before != null) {
                announce(before.claims(), state.claims());
            }
        }
        return state;
    }

    /** Tells mods which claims protect something else now that a file could be read again. */
    private void announce(Map<String, Claim> before, Map<String, Claim> after) {
        Set<String> ids = new LinkedHashSet<>(before.keySet());
        ids.addAll(after.keySet());
        ids.stream()
                .filter(id -> !Objects.equals(before.get(id), after.get(id)))
                .forEach(id -> HeldChanges.send(() -> publisher.publish(new ClaimChanged(id))));
    }

    private ClaimsState read() {
        // Asked first: the save gives a file up until the next start once it could not open it.
        boolean locked = files.read(file.path()) instanceof Stored.Unopened;
        Save save = save();
        Optional<Land> land = locked ? Optional.empty() : save.read().flatMap(json -> understood(json, file.path()));
        if (land.isPresent()) {
            retryAt = null;
            keepCopy(land.get());
            return ClaimsState.of(land.get(), Optional.empty());
        }
        // A damaged file is moved away, so after another restart it is missing. The copy tells that from a new server.
        Stored kept = files.read(copy());
        retryAt = locked || kept instanceof Stored.Unopened ? clock.now().plus(RETRY) : null;
        if (kept instanceof Stored.Missing && !locked) {
            if (save.state() == Save.State.EMPTY) {
                return ClaimsState.of(Land.NONE, Optional.empty());
            }
            files.write(copy(), "");
        }
        Optional<Land> last = kept instanceof Stored.Content content
                ? saveText.read(content.text())
                        .filter(found -> found.version() == VERSION)
                        .flatMap(found -> understood(found.body(), copy()))
                : Optional.empty();
        if (last.isPresent()) {
            log.warn("Could not read " + file.path() + ", so land is protected by the last copy that could be read."
                    + " Nobody can change claims until an admin accepts that copy or repairs the file");
            return ClaimsState.of(last.get(), Optional.of(Problem.USING_COPY));
        }
        log.warn("Could not read " + file.path() + " or its copy, so no land is protected from players. Nobody can"
                + " claim land until an admin accepts the empty list or puts a file back");
        return ClaimsState.of(Land.NONE, Optional.of(Problem.NOTHING_READABLE));
    }

    private Optional<Land> understood(String json, Path from) {
        try {
            return Optional.of(file.read(json));
        } catch (RuntimeException e) {
            log.error("Could not understand " + from + " (" + e.getClass().getSimpleName() + ")", null);
            return Optional.empty();
        }
    }

    private void keepIfTaken(ClaimsState now, Claim claim, Claim next, Optional<PlayerId> who) {
        boolean nothingTaken = next.owner().equals(claim.owner())
                && next.name().equals(claim.name())
                && next.openToUse() == claim.openToUse()
                && next.chunks().containsAll(claim.chunks())
                && claim.trusted().entrySet().stream()
                        .allMatch(had -> enough(next.trusted().get(had.getKey()), had.getValue()));
        if (!nothingTaken) {
            keepBefore(now, claim.owner(), who);
        }
    }

    // A failure is logged there, and the admin's change goes on.
    private void keepBefore(ClaimsState now, Optional<PlayerId> from, Optional<PlayerId> who) {
        if (who.isPresent() && !from.equals(who)) {
            files.keep(file.path(), "before-admin", saveText.wrap(VERSION, file.write(now.land())), COPIES_KEPT);
        }
    }

    // A failure is logged there. The claims themselves are safe, so the change goes on.
    private void keepCopy(Land land) {
        files.write(copy(), saveText.wrap(VERSION, file.write(land)));
    }

    private Path copy() {
        return file.path().resolveSibling(file.path().getFileName() + ".last-good");
    }

    private Save save() {
        return saves.file("controlcore", file.path(), SaveFormat.version(VERSION));
    }
}
