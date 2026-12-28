package net.ofatech.controlcore.application.players;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import net.ofatech.controlcore.api.PlayerAct;
import net.ofatech.controlcore.application.component.ModEventHandler;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.PlayerLeft;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.game.Messenger;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * Private messages and who a player ignores. Message text is never stored or logged. An ignored sender gets the same
 * answers as anybody else; admins' messages and chat always arrive.
 */
@SuppressWarnings("rawtypes")
@AutoService(ModEventHandler.class)
public final class MessageService implements ModEventHandler<PlayerLeft> {

    private static final String IGNORED = "messages.ignored";
    private static final int MAX_TEXT = 256;
    private static final int MAX_IGNORED = 100;
    private static final int BURST = 5;
    private static final Duration BURST_TIME = Duration.ofSeconds(10);

    private final PlayerDirectory directory;
    private final PlayerData data;
    private final PlayerModeration moderation;
    private final Messenger messenger;
    private final Texts texts;
    private final Clock clock;
    private final SettingPermissionPolicy policy;
    private final MessageSettings settings;
    private final PlayerActRefusals stops;
    private final ChatFilter filter;
    private final Map<PlayerId, Deque<Instant>> sentAt = new ConcurrentHashMap<>();
    private final Map<PlayerId, PlayerId> replyTo = new ConcurrentHashMap<>();
    private final Set<PlayerId> toldAboutTheLog = ConcurrentHashMap.newKeySet();

    public MessageService(
            PlayerDirectory directory,
            PlayerData data,
            PlayerModeration moderation,
            Messenger messenger,
            Texts texts,
            Clock clock,
            SettingPermissionPolicy policy,
            MessageSettings settings,
            PlayerActRefusals stops,
            ChatGate chat,
            ChatFilter filter) {
        this.stops = stops;
        this.filter = filter;
        this.directory = directory;
        this.data = data;
        this.moderation = moderation;
        this.messenger = messenger;
        this.texts = texts;
        this.clock = clock;
        this.policy = policy;
        this.settings = settings;
        chat.hearing(this::hears);
    }

    boolean hidden(PlayerId viewer, PlayerId other) {
        return directory.hidden(viewer, other);
    }

    /** An online player by name or UUID. */
    public Optional<PlayerId> online(String nameOrId) {
        return directory.onlineNamed(nameOrId);
    }

    /** A player this server knows, online or not. */
    public Optional<PlayerId> known(String nameOrId) {
        return directory.local(nameOrId);
    }

    public String name(PlayerId player) {
        return directory.nameOf(player);
    }

    public Result<PlayerId> send(PlayerId from, PlayerId to, String text) {
        if (!settings.messages()) {
            return failure("Off");
        }
        Optional<Error> stopped = stops.refusal(from, PlayerAct.MESSAGE);
        if (stopped.isPresent()) {
            return Result.failure(stopped.get());
        }
        if (from.equals(to)) {
            return failure("Self");
        }
        // Somebody who wrote to this player has shown they are here, so they can still be answered.
        if (!directory.online(from)
                || !directory.online(to)
                || directory.hidden(from, to) && !to.equals(replyTo.get(from))) {
            return failure("NotOnline");
        }
        if (moderation.activeMute(from).isPresent()) {
            return failure("Muted");
        }
        if (text == null || blank(text) || text.length() > MAX_TEXT || !Names.plain(text.replace("\u200D", ""))) {
            return failure("BadText");
        }
        if (ignored(from).contains(to)) {
            return failure("YouIgnoreThem");
        }
        if (!withinRate(from)) {
            return failure("TooFast");
        }
        ChatFilter.Check refused = filter.filterOnly(from, text);
        if (!refused.allowed()) {
            Translator tr = texts.forPlayer(Optional.of(from));
            return Result.failure(Error.validation("Chat.Blocked", Text.of(filter.refusalMessage(tr))));
        }
        if (reaches(from, to)) {
            replyTo.put(to, from);
            messenger.send(
                    to,
                    texts.forPlayer(Optional.of(to))
                            .t("controlcore.messages.from", "player", directory.nameOf(from), "text", text));
        }
        return Result.success(to);
    }

    /** Some letters show as nothing without counting as spaces. */
    private static boolean blank(String text) {
        return text.codePoints()
                .allMatch(c -> Character.isWhitespace(c)
                        || Character.isSpaceChar(c)
                        || "\u115F\u1160\u3164\uFFA0\u2800\u200D".indexOf(c) >= 0);
    }

    /** A refused command is in the server's log too. */
    public void tellAboutTheLog(PlayerId player) {
        if (firstByCommand(player)) {
            messenger.send(player, texts.forPlayer(Optional.of(player)).t("controlcore.messages.logged"));
        }
    }

    public Optional<PlayerId> lastWriter(PlayerId player) {
        return Optional.ofNullable(replyTo.get(player));
    }

    public Result<PlayerId> reply(PlayerId from, String text) {
        return lastWriter(from).map(to -> send(from, to, text)).orElseGet(() -> failure("NoReply"));
    }

    /** True once per session: the time to say that commands are kept in the server's log. */
    public boolean firstByCommand(PlayerId player) {
        return toldAboutTheLog.add(player);
    }

    public List<PlayerId> ignored(PlayerId player) {
        return data.get(player, IGNORED).filter(stored -> !stored.isBlank()).stream()
                .flatMap(stored -> List.of(stored.split(",")).stream())
                .flatMap(MessageService::stored)
                .toList();
    }

    private static Stream<PlayerId> stored(String id) {
        try {
            return Stream.of(PlayerId.of(UUID.fromString(id)));
        } catch (IllegalArgumentException damaged) {
            return Stream.empty();
        }
    }

    public synchronized Result<PlayerId> ignore(PlayerId player, PlayerId other) {
        if (player.equals(other)) {
            return failure("Self");
        }
        List<PlayerId> list = new ArrayList<>(ignored(player));
        if (!list.contains(other)) {
            if (list.size() >= MAX_IGNORED) {
                return failure("IgnoreFull");
            }
            list.add(other);
        }
        return keep(player, list, other);
    }

    public synchronized Result<PlayerId> unignore(PlayerId player, PlayerId other) {
        List<PlayerId> list = new ArrayList<>(ignored(player));
        list.remove(other);
        return keep(player, list, other);
    }

    /** Whether what {@code sender} writes is shown to {@code listener}. */
    public boolean reaches(PlayerId sender, PlayerId listener) {
        return !ignored(listener).contains(sender) || policy.isAdmin(sender);
    }

    @Override
    public Class<PlayerLeft> eventType() {
        return PlayerLeft.class;
    }

    @Override
    public void handle(PlayerLeft event) {
        PlayerId left = event.player().id();
        replyTo.remove(left);
        toldAboutTheLog.remove(left);
        forgetOldSends();
    }

    private boolean hears(PlayerId listener, PlayerId sender) {
        return !settings.ignoreHidesChat() || reaches(sender, listener);
    }

    // Only times too old to count are dropped, so leaving and coming back does not reset the limit.
    private synchronized void forgetOldSends() {
        Instant old = clock.now().minus(BURST_TIME);
        sentAt.values().removeIf(times -> times.isEmpty() || !times.peekLast().isAfter(old));
    }

    private synchronized boolean withinRate(PlayerId from) {
        Instant now = clock.now();
        Deque<Instant> times = sentAt.computeIfAbsent(from, id -> new ArrayDeque<>());
        while (!times.isEmpty() && !times.peekFirst().isAfter(now.minus(BURST_TIME))) {
            times.removeFirst();
        }
        if (times.size() >= BURST) {
            return false;
        }
        times.addLast(now);
        return true;
    }

    private Result<PlayerId> keep(PlayerId player, List<PlayerId> list, PlayerId other) {
        if (!data.writable()) {
            return failure("NotSaved");
        }
        if (list.isEmpty()) {
            data.remove(player, IGNORED);
        } else {
            data.put(
                    player,
                    IGNORED,
                    String.join(
                            ",", list.stream().map(id -> id.value().toString()).toList()));
        }
        return Result.success(other);
    }

    public static <T> Result<T> failure(String code) {
        Text text = switch (code) {
            case "Off" -> Text.key("controlcore.errors.messages.off", "Private messages are turned off.");
            case "Self" -> Text.key("controlcore.errors.messages.self", "That is you.");
            case "NotOnline" -> Text.key("controlcore.errors.messages.not_online", "That player is not online.");
            case "Unknown" -> Text.key("controlcore.errors.messages.unknown", "No player by that name is known.");
            case "Muted" -> Text.key("controlcore.errors.messages.muted", "You are muted.");
            case "BadText" ->
                Text.key(
                        "controlcore.errors.messages.bad_text",
                        "A message needs 1 to 256 letters, with no line breaks or hidden characters.");
            case "YouIgnoreThem" ->
                Text.key(
                        "controlcore.errors.messages.you_ignore_them",
                        "You ignore that player. Stop ignoring them to write.");
            case "TooFast" ->
                Text.key("controlcore.errors.messages.too_fast", "Too many messages. Wait a few seconds.");
            case "NoReply" -> Text.key("controlcore.errors.messages.no_reply", "Nobody has written to you.");
            case "IgnoreFull" ->
                Text.key("controlcore.errors.messages.ignore_full", "You can ignore up to 100 players.");
            case "NotYours" ->
                Text.key("controlcore.errors.messages.not_yours", "A player can only do this as themselves.");
            case "NotSaved" ->
                Text.key(
                        "controlcore.errors.messages.not_saved",
                        "Player data could not be opened, so this cannot be kept.");
            default -> throw new IllegalArgumentException(code);
        };
        return Result.failure(Error.validation("Messages." + code, text));
    }
}
