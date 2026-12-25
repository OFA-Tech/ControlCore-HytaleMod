package net.ofatech.controlcore.application.bans;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.Bans;
import net.ofatech.controlcore.domain.ports.game.Bans.Ban;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class BansService {

    public static final String NODE = "bans";
    public static final String TARGET = "ban:";
    static final List<String> LENGTHS = List.of("permanent", "1h", "1d", "7d", "30d");

    private static final Pattern LENGTH = Pattern.compile("(\\d{1,4})\\s*([mhdw])");
    private static final String SEPARATOR = "\u001f";
    private static final Duration RETRY_UNKNOWN = Duration.ofMinutes(10);

    private final Bans bans;
    private final ChangeHistory history;
    private final SettingPermissionPolicy policy;
    private final Permissions permissions;
    private final Texts texts;
    private final Clock clock;
    private final Map<PlayerId, String> names = new ConcurrentHashMap<>();
    private final Set<PlayerId> asked = ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, Instant> notFound = new ConcurrentHashMap<>();
    private final Map<PlayerId, String> lastSeen = new ConcurrentHashMap<>();
    private final Map<PlayerId, String> banning = new ConcurrentHashMap<>();
    private volatile boolean seen;
    private final Setting<Boolean> heads;

    public BansService(
            Bans bans,
            ChangeHistory history,
            SettingPermissionPolicy policy,
            Permissions permissions,
            Texts texts,
            Clock clock,
            SettingsRegistry settings) {
        this.bans = bans;
        this.heads = settings.register(SettingDefinition.server("controlcore", "player-heads", SettingType.bool(), true)
                        .named(Text.key("controlcore.settings.player_heads.name", "Show player heads"))
                        .describedAs(Text.key(
                                "controlcore.settings.player_heads.desc",
                                "Shows player heads in the Players list and the hub, and the full character on the Details page. The"
                                        + " pictures come from hyvatar.io, which gets the name of every player shown"
                                        + " there; turn off to show only initials."))
                        .inCategory(Text.key("controlcore.settings.category.bans", "Bans")))
                .value();
        this.history = history;
        this.policy = policy;
        this.permissions = permissions;
        this.texts = texts;
        this.clock = clock;
    }

    private final List<Runnable> listeners = new CopyOnWriteArrayList<>();

    private void changed() {
        for (Runnable listener : listeners) {
            try {
                listener.run();
            } catch (Throwable listenerFailed) {
                Failures.throwIfFatal(listenerFailed);
                listeners.remove(listener);
            }
        }
    }

    public Subscription onChange(Runnable listener) {
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get()) || permissions.hasOwn(who.get(), NODE);
    }

    public void remember(PlayerId id, String name) {
        if (name != null && !name.isBlank()) {
            names.put(id, name);
        }
    }

    public CompletableFuture<Optional<PlayerId>> lookup(String nameOrId) {
        String input = nameOrId == null ? "" : nameOrId.strip();
        if (input.isEmpty()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return bans.lookup(input)
                .thenApply(profile -> profile.map(found -> {
                    remember(found.id(), found.name());
                    return found.id();
                }));
    }

    public Optional<String> knownName(PlayerId id) {
        return Optional.ofNullable(names.get(id));
    }

    public CompletableFuture<Optional<String>> resolve(PlayerId id) {
        String known = names.get(id);
        if (known != null) {
            return CompletableFuture.completedFuture(Optional.of(known));
        }
        Instant failed = notFound.get(id);
        if (failed != null && failed.plus(RETRY_UNKNOWN).isAfter(clock.now())) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return bans.nameOf(id).thenApply(found -> {
            if (found.isPresent()) {
                remember(id, found.get());
                notFound.remove(id);
            } else {
                notFound.put(id, clock.now());
            }
            return found;
        });
    }

    public String name(PlayerId id) {
        String known = names.get(id);
        if (known != null) {
            return known;
        }
        if (asked.add(id)) {
            resolve(id);
        }
        return id.value().toString();
    }

    public List<Ban> all() {
        return bans.all().stream()
                .sorted(Comparator.comparing(Ban::at).reversed())
                .toList();
    }

    public Optional<Ban> find(PlayerId id) {
        return bans.all().stream().filter(ban -> ban.target().equals(id)).findFirst();
    }

    public String details(Ban ban, Translator tr) {
        Instant now = clock.now();
        String length = ban.expires().isEmpty()
                ? tr.t("controlcore.bans.permanent")
                : ban.inEffect(now)
                        ? tr.t(
                                "controlcore.bans.until",
                                "when",
                                when(ban.expires().get()))
                        : tr.t(
                                "controlcore.bans.expired",
                                "when",
                                when(ban.expires().get()));
        return tr.t(
                "controlcore.bans.details",
                "when",
                when(ban.at()),
                "who",
                ban.by().map(this::name).orElse(tr.t("controlcore.bans.console")),
                "length",
                length,
                "reason",
                ban.reason().isBlank() ? tr.t("controlcore.bans.no_reason") : ban.reason());
    }

    public String when(Instant instant) {
        return PlainText.when(instant);
    }

    private static Error unknownPlayer(String input) {
        return Error.notFound(
                "Bans.UnknownPlayer",
                Text.key("controlcore.errors.bans.unknown_player", "No Hytale player is called {player}.")
                        .with("player", PlainText.oneLine(input, PlainText.MAX_SHOWN_INPUT)));
    }

    public static Error protectedAdmin(String player) {
        return Error.forbidden(
                "Players.ProtectedAdmin",
                Text.key("controlcore.errors.players.protected_admin", "Only admins can do that to {player}.")
                        .with("player", player));
    }

    public CompletableFuture<Result<String>> ban(
            Optional<PlayerId> who, String player, String length, String reason, Translator tr) {
        if (!mayManage(who)) {
            return CompletableFuture.completedFuture(Result.failure(forbidden()));
        }
        Result<Optional<Duration>> duration = duration(length);
        if (duration.isFailure()) {
            return CompletableFuture.completedFuture(Result.failure(duration.error()));
        }
        String input = player == null ? "" : player.strip();
        if (input.isEmpty()) {
            return CompletableFuture.completedFuture(Result.failure(Error.validation(
                    "Bans.NoPlayer", Text.key("controlcore.errors.bans.no_player", "Type a player name first."))));
        }
        if (input.length() > PlainText.MAX_SHOWN_INPUT) {
            return CompletableFuture.completedFuture(Result.failure(unknownPlayer(input)));
        }
        ChangeContext.Attribution attribution = ChangeContext.current();
        return bans.lookup(input)
                .thenApply(profile -> ChangeContext.as(attribution, () -> {
                    if (profile.isEmpty()) {
                        return Result.<String>failure(unknownPlayer(input));
                    }
                    PlayerId target = profile.get().id();
                    remember(target, profile.get().name());
                    return commitBan(who, target, duration.value(), reason, tr);
                }));
    }

    private Result<String> commitBan(
            Optional<PlayerId> who, PlayerId target, Optional<Duration> length, String reason, Translator tr) {
        Result<Ban> planned = planBan(who, target, length, reason);
        if (planned.isFailure()) {
            return Result.failure(planned.error());
        }
        Ban ban = planned.value();
        boolean done = false;
        try {
            done = bans.ban(ban);
        } finally {
            boolean banned = done;
            HeldChanges.during(() -> finishBan(ban, banned));
        }
        if (!done) {
            return Result.failure(Error.failure(
                    "Bans.Failed", Text.key("controlcore.errors.bans.failed", "The ban list could not be changed.")));
        }
        changed();
        return Result.success(tr.t(
                "controlcore.bans.banned",
                "player",
                name(target),
                "length",
                ban.expires()
                        .map(end -> tr.t("controlcore.bans.until", "when", when(end)))
                        .orElse(tr.t("controlcore.bans.permanent"))));
    }

    /**
     * Hytale disconnects a banned player, and tells every mod, before its ban call returns. So that call is made outside
     * the lock, and until {@link #finishBan} nothing else here touches the player's ban.
     */
    private synchronized Result<Ban> planBan(
            Optional<PlayerId> who, PlayerId target, Optional<Duration> length, String reason) {
        if (who.isPresent() && who.get().equals(target)) {
            return Result.failure(
                    Error.validation("Bans.Self", Text.key("controlcore.errors.bans.self", "You can't ban yourself.")));
        }
        if (who.isPresent() && !policy.isAdmin(who.get()) && policy.isAdmin(target)) {
            return Result.failure(protectedAdmin(name(target)));
        }
        if (banning.containsKey(target)
                || find(target).filter(ban -> ban.inEffect(clock.now())).isPresent()) {
            return Result.failure(Error.validation(
                    "Bans.AlreadyBanned",
                    Text.key("controlcore.errors.bans.already", "{player} is already banned.")
                            .with("player", name(target))));
        }
        Instant now = clock.now();
        banning.put(target, find(target).map(BansService::encode).orElse(""));
        return Result.success(
                new Ban(target, who, now, length.map(now::plus), PlainText.oneLine(reason, PlainText.MAX_REASON)));
    }

    private synchronized void finishBan(Ban ban, boolean done) {
        String before = banning.remove(ban.target());
        if (done) {
            String after = encode(ban);
            lastSeen.put(ban.target(), after);
            history.record(Kind.BAN, target(ban.target()), before, after, false);
        }
    }

    public Result<String> unban(Optional<PlayerId> who, String player, Translator tr) {
        return HeldChanges.during(() -> unbanLocked(who, player, tr));
    }

    private synchronized Result<String> unbanLocked(Optional<PlayerId> who, String player, Translator tr) {
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        if (player == null || player.isBlank()) {
            return Result.failure(Error.validation(
                    "Bans.NoPlayer", Text.key("controlcore.errors.bans.no_player", "Type a player name first.")));
        }
        Optional<Ban> found = matching(player).filter(ban -> !banning.containsKey(ban.target()));
        if (found.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Bans.NotBanned",
                    Text.key("controlcore.errors.bans.not_banned", "{player} is not banned.")
                            .with("player", PlainText.oneLine(player, PlainText.MAX_SHOWN_INPUT))));
        }
        Ban ban = found.get();
        if (!bans.unban(ban.target())) {
            return Result.failure(Error.failure(
                    "Bans.Failed", Text.key("controlcore.errors.bans.failed", "The ban list could not be changed.")));
        }
        lastSeen.remove(ban.target());
        history.record(Kind.BAN, target(ban.target()), encode(ban), "", false);
        changed();
        return Result.success(tr.t("controlcore.bans.unbanned", "player", name(ban.target())));
    }

    public Result<?> restore(String target, String encoded, Optional<PlayerId> who) {
        Optional<PlayerId> id = idOf(target);
        if (id.isEmpty()) {
            return Result.failure(Error.notFound("Bans.Unknown", target));
        }
        if (encoded.isEmpty()) {
            if (find(id.get()).isEmpty()) {
                return Result.success(true);
            }
            bans.unban(id.get());
            lastSeen.remove(id.get());
            history.record(
                    Kind.BAN, target, find(id.get()).map(BansService::encode).orElse(""), "", false);
            changed();
            return Result.success(true);
        }
        Ban ban = decode(id.get(), encoded, who, clock.now());
        String before = find(id.get()).map(BansService::encode).orElse("");
        if (find(id.get()).isPresent()) {
            bans.unban(id.get());
        }
        bans.ban(ban);
        String after = encode(ban);
        lastSeen.put(id.get(), after);
        history.record(Kind.BAN, target, before, after, false);
        changed();
        return Result.success(true);
    }

    public void checkOutsideChanges() {
        HeldChanges.during(() -> checkOutsideChangesLocked());
    }

    private synchronized void checkOutsideChangesLocked() {
        Map<PlayerId, String> now = new ConcurrentHashMap<>();
        for (Ban ban : bans.all()) {
            now.put(ban.target(), encode(ban));
        }
        if (!seen) {
            seen = true;
            lastSeen.putAll(now);
            return;
        }
        List<PlayerId> changed = new ArrayList<>();
        now.forEach((id, value) -> {
            if (!value.equals(lastSeen.get(id))) {
                changed.add(id);
            }
        });
        lastSeen.keySet().forEach(id -> {
            if (!now.containsKey(id)) {
                changed.add(id);
            }
        });
        changed.removeIf(banning::containsKey);
        for (PlayerId id : changed) {
            String before = lastSeen.getOrDefault(id, "");
            String after = now.getOrDefault(id, "");
            Runnable record = () -> {
                ChangeContext.fromOutside(() -> history.record(Kind.BAN, target(id), before, after, false));
                changed();
            };
            if (names.containsKey(id)) {
                record.run();
            } else {
                bans.nameOf(id).whenComplete((found, failure) -> {
                    if (found != null) {
                        found.ifPresent(name -> remember(id, name));
                    }
                    record.run();
                });
            }
        }
        lastSeen.clear();
        lastSeen.putAll(now);
    }

    public String what(String target, Translator tr) {
        String text = target.startsWith(TARGET) ? target.substring(TARGET.length()) : target;
        int split = text.indexOf(':');
        String player = split >= 0 && split + 1 < text.length()
                ? text.substring(split + 1)
                : idOf(target).map(this::name).orElse(text);
        return tr.t("controlcore.history.what.ban", "player", player);
    }

    private String target(PlayerId id) {
        String known = names.get(id);
        return TARGET + id.value() + (known == null ? "" : ":" + known);
    }

    public String shown(String value, Translator tr) {
        if (value.isEmpty()) {
            return tr.t("controlcore.history.value.not_banned");
        }
        Ban ban = decode(PlayerId.of(new UUID(0, 0)), value, Optional.empty(), Instant.EPOCH);
        String length = ban.expires()
                .map(end -> tr.t("controlcore.bans.until", "when", when(end)))
                .orElse(tr.t("controlcore.bans.permanent"));
        return ban.reason().isBlank()
                ? tr.t("controlcore.history.value.banned", "length", length)
                : tr.t("controlcore.history.value.banned_reason", "length", length, "reason", ban.reason());
    }

    public List<PlayersView.Choice> lengths(Translator tr) {
        return LENGTHS.stream()
                .map(id -> new PlayersView.Choice(id, tr.t("controlcore.bans.length." + id)))
                .toList();
    }

    public boolean showHeads() {
        return heads.get();
    }

    public static Result<Optional<Duration>> duration(String text) {
        String value = text == null ? "" : text.strip().toLowerCase(Locale.ROOT);
        if (value.isEmpty() || value.equals("permanent") || value.equals("perm") || value.equals("forever")) {
            return Result.success(Optional.empty());
        }
        Matcher matcher = LENGTH.matcher(value);
        if (matcher.matches()) {
            long amount = Long.parseLong(matcher.group(1));
            if (amount > 0) {
                Duration duration = switch (matcher.group(2)) {
                    case "m" -> Duration.ofMinutes(amount);
                    case "h" -> Duration.ofHours(amount);
                    case "d" -> Duration.ofDays(amount);
                    default -> Duration.ofDays(amount * 7);
                };
                return Result.success(Optional.of(duration));
            }
        }
        return Result.failure(Error.validation(
                "Bans.BadLength",
                Text.key(
                                "controlcore.errors.bans.length",
                                "'{length}' is not a ban length. Use permanent or a number with m, h, d or w,"
                                        + " for example 30m, 12h, 7d.")
                        .with("length", text == null ? "" : text)));
    }

    private Optional<Ban> matching(String player) {
        String text = player == null ? "" : player.strip();
        return bans.all().stream()
                .filter(ban -> ban.target().value().toString().equalsIgnoreCase(text)
                        || name(ban.target()).equalsIgnoreCase(text))
                .findFirst();
    }

    private static Optional<PlayerId> idOf(String target) {
        String text = target.startsWith(TARGET) ? target.substring(TARGET.length()) : target;
        int split = text.indexOf(':');
        text = split >= 0 ? text.substring(0, split) : text;
        try {
            return Optional.of(PlayerId.of(UUID.fromString(text)));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    static String encode(Ban ban) {
        return ban.expires().map(Instant::toString).orElse("") + SEPARATOR + ban.reason();
    }

    static Ban decode(PlayerId target, String value, Optional<PlayerId> by, Instant at) {
        int split = value.indexOf(SEPARATOR);
        String expires = split < 0 ? "" : value.substring(0, split);
        String reason = split < 0 ? value : value.substring(split + 1);
        Optional<Instant> end;
        try {
            end = expires.isEmpty() ? Optional.empty() : Optional.of(Instant.parse(expires));
        } catch (RuntimeException e) {
            end = Optional.empty();
        }
        return new Ban(target, by, at, end, reason);
    }

    private static Error forbidden() {
        return Error.forbidden(
                "Bans.Forbidden", Text.key("controlcore.errors.bans.forbidden", "Only admins can manage bans."));
    }
}
