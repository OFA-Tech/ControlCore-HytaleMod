package net.ofatech.controlcore.application.hud;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import net.ofatech.controlcore.api.HudApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.SettingChanged;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.hud.HudElement;
import net.ofatech.controlcore.domain.model.hud.HudPart;
import net.ofatech.controlcore.domain.model.settings.SettingDefinition;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.settings.SettingSnapshot;
import net.ofatech.controlcore.domain.model.settings.SettingType;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.HudDisplay;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(HudApi.class)
public final class HudService implements HudApi {

    static final String NAMESPACE = "controlcore";
    static final String PART_PREFIX = "hud.";
    static final String RULE_PREFIX = "hud-rule.";

    static final String PLAYERS_CHOOSE = "Players choose";
    static final String HIDDEN_UNTIL_CHOSEN = "Hidden until a player turns it on";
    static final String ALWAYS_HIDDEN = "Always hidden";
    static final String ALWAYS_SHOWN = "Always shown";
    static final String CONTEXT_RULES = "hud-context-rules";

    private static final Duration ANSWER_TIME = Duration.ofSeconds(10);
    private static final Text CATEGORY = Text.key("controlcore.hud.category", "HUD");

    private final SettingsRegistry settings;
    private final HudDisplay display;
    private final Players players;
    private final Log log;
    private final Map<HudPart, Setting<Boolean>> preferences = new EnumMap<>(HudPart.class);
    private final Map<HudPart, Setting<String>> rules = new EnumMap<>(HudPart.class);
    private final Map<SettingId, HudElement> elements = new ConcurrentHashMap<>();
    private final Set<PlayerId> hiddenAll = ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, Set<HudPart>> hiddenByUs = new ConcurrentHashMap<>();
    // Sent to be hidden with no yes yet: a later change has to undo these too.
    private final Map<PlayerId, Set<HudPart>> unconfirmed = new ConcurrentHashMap<>();
    private final Map<PlayerId, Sent> latest = new ConcurrentHashMap<>();
    // Held while an update is worked out and handed over, never by the answer.
    // Keyed by the connection, so it goes when Hytale drops that: nothing stays for players who left.
    private final Map<Object, Session> sessions = Collections.synchronizedMap(new WeakHashMap<>());
    private final Clock clock;
    private final Set<PlayerId> unshown = ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, Map<SettingId, Boolean>> shownElements = new ConcurrentHashMap<>();
    private final PlayerContext context;
    private final Setting<List<String>> contextRules;

    private final ActingPlayers acting;

    public HudService(
            SettingsRegistry settings,
            HudDisplay display,
            Players players,
            PlayerContext context,
            Log log,
            Clock clock,
            ActingPlayers acting) {
        this.acting = acting;
        this.settings = settings;
        this.display = display;
        this.players = players;
        this.context = context;
        this.log = log;
        this.clock = clock;
        this.contextRules = settings.register(SettingDefinition.server(
                                NAMESPACE, CONTEXT_RULES, SettingType.textList(30, 80), List.<String>of())
                        .named(Text.key("controlcore.settings.hud_context_rules.name", "HUD by situation"))
                        .describedAs(Text.key(
                                "controlcore.settings.hud_context_rules.desc",
                                "One rule per line: part hide|show when. E.g. compass hide world:lobby, chat hide combat,"
                                        + " hotbar show mode:creative."))
                        .inCategory(CATEGORY))
                .value();
        for (HudPart part : HudPart.values()) {
            preferences.put(
                    part,
                    settings.register(SettingDefinition.player(
                                            NAMESPACE, PART_PREFIX + part.slug(), SettingType.bool(), true)
                                    .named(part.nameText())
                                    .describedAs(Text.key(
                                            "controlcore.settings.hud_part.desc",
                                            "Show this part of the HUD. The server can force it on or off."))
                                    .inCategory(CATEGORY))
                            .value());
            rules.put(
                    part,
                    settings.register(SettingDefinition.server(
                                            NAMESPACE,
                                            RULE_PREFIX + part.slug(),
                                            SettingType.choice(
                                                    PLAYERS_CHOOSE, HIDDEN_UNTIL_CHOSEN, ALWAYS_HIDDEN, ALWAYS_SHOWN),
                                            PLAYERS_CHOOSE)
                                    .named(part.nameText())
                                    .describedAs(Text.key(
                                            "controlcore.settings.hud_rule.desc",
                                            "Who decides whether players see this part of the HUD."))
                                    .inCategory(CATEGORY)
                                    .optionsKey("controlcore.hud.rules"))
                            .value());
        }
    }

    @Override
    public HudApi actingFor(PlayerId player) {
        return new ActingHud(this, acting.of(player));
    }

    @Override
    public Result<HudElement> register(HudElement element) {
        Result<Setting<Boolean>> preference = settings.register(SettingDefinition.player(
                        element.preferenceId().namespace(),
                        element.preferenceId().key(),
                        SettingType.bool(),
                        element.visibleByDefault())
                .named(element.nameText())
                .describedAs(element.descriptionText())
                .inCategory(CATEGORY));
        if (preference.isFailure()) {
            return Result.failure(preference.error());
        }
        elements.put(element.id(), element);
        log.debug("HUD " + element.id() + " registered");
        players.online().forEach(player -> applyElements(player.id()));
        return Result.success(element);
    }

    @Override
    public List<HudElement> elements() {
        List<HudElement> list = new ArrayList<>(elements.values());
        list.sort((a, b) -> a.id().compareTo(b.id()));
        return list;
    }

    @Override
    public boolean isVisible(PlayerId player, SettingId id) {
        HudElement element = elements.get(id);
        if (element == null || hiddenAll.contains(player)) {
            return false;
        }
        return settings.read(element.preferenceId(), Optional.of(player))
                .map(snapshot -> Boolean.parseBoolean(snapshot.value()))
                .orElse(element.visibleByDefault());
    }

    @Override
    public boolean isVisible(PlayerId player, HudPart part) {
        if (hiddenAll.contains(player)) {
            return false;
        }
        Optional<Boolean> situation = situation(player, part);
        if (situation.isPresent()) {
            return situation.get();
        }
        String rule = rules.get(part).get();
        if (ALWAYS_HIDDEN.equals(rule)) {
            return false;
        }
        if (ALWAYS_SHOWN.equals(rule)) {
            return true;
        }
        Result<SettingSnapshot> own =
                settings.read(preferences.get(part).definition().id(), Optional.of(player));
        if (own.isSuccess() && own.value().overridden()) {
            return Boolean.parseBoolean(own.value().value());
        }
        return !HIDDEN_UNTIL_CHOSEN.equals(rule);
    }

    @Override
    public boolean isHidden(PlayerId player) {
        return hiddenAll.contains(player);
    }

    @Override
    public void setHidden(PlayerId player, boolean hidden) {
        boolean[] changed = {false};
        whileHere(player, session -> changed[0] = hidden ? hiddenAll.add(player) : hiddenAll.remove(player));
        if (changed[0]) {
            apply(player);
        }
    }

    public void apply(PlayerId player) {
        applyParts(player);
        applyElements(player);
    }

    void onSettingChanged(SettingChanged change) {
        SettingId id = change.id();
        if (NAMESPACE.equals(id.namespace())
                && (id.key().startsWith(RULE_PREFIX) || id.key().equals(CONTEXT_RULES))) {
            players.online().forEach(player -> {
                try {
                    applyParts(player.id());
                } catch (Throwable e) {
                    log.error("Could not update the HUD of " + player.name(), e);
                    Failures.throwIfFatal(e);
                }
            });
        } else if (NAMESPACE.equals(id.namespace()) && id.key().startsWith(PART_PREFIX)) {
            change.player().ifPresent(this::applyParts);
        } else if (elements.values().stream()
                .anyMatch(element -> element.preferenceId().equals(id))) {
            change.player().ifPresent(this::applyElements);
        }
    }

    /** Called while Hytale still lists the player: from now until they connect again, nothing is done for them. */
    void forget(PlayerId player) {
        players.connection(player).ifPresent(connection -> {
            Session session = session(connection);
            synchronized (session) {
                session.left = true;
                // First, so that an answer arriving now finds nothing to write back.
                latest.remove(player);
                hiddenAll.remove(player);
                hiddenByUs.remove(player);
                unconfirmed.remove(player);
                unshown.remove(player);
                shownElements.remove(player);
            }
        });
    }

    private Session session(Object connection) {
        return sessions.computeIfAbsent(connection, key -> new Session());
    }

    /**
     * Runs {@code work} if the player is connected and not leaving, one at a time for each player. It must not wait for
     * a world or call a mod.
     */
    private void whileHere(PlayerId player, Consumer<Session> work) {
        players.connection(player).ifPresent(connection -> {
            Session session = session(connection);
            synchronized (session) {
                if (!session.left) {
                    work.accept(session);
                }
            }
        });
    }

    /** Connected and not leaving: only then may anything be kept or shown for the player. */
    public boolean isHere(PlayerId player) {
        boolean[] here = {false};
        whileHere(player, session -> here[0] = true);
        return here[0];
    }

    private void applyParts(PlayerId player) {
        // In order, so that the world gets the updates as they were made.
        whileHere(player, session -> sendParts(player));
    }

    private static final class Session {
        private volatile boolean left;
    }

    private void sendParts(PlayerId player) {
        Set<HudPart> hide = EnumSet.noneOf(HudPart.class);
        for (HudPart part : HudPart.values()) {
            if (!isVisible(player, part)) {
                hide.add(part);
            }
        }
        Set<HudPart> before = EnumSet.noneOf(HudPart.class);
        before.addAll(hiddenByUs.getOrDefault(player, Set.of()));
        before.addAll(unconfirmed.getOrDefault(player, Set.of()));
        Set<HudPart> show = EnumSet.noneOf(HudPart.class);
        show.addAll(before);
        show.removeAll(hide);
        Sent last = latest.get(player);
        Instant now = clock.now();
        if (last != null && !last.answered && last.same(hide, show) && now.isBefore(last.at.plus(ANSWER_TIME))) {
            return;
        }
        Sent mine = new Sent(hide, show, now);
        latest.put(player, mine);
        if (hide.isEmpty() && show.isEmpty()) {
            mine.answered = true;
            unshown.remove(player);
            return;
        }
        before.addAll(hide);
        unconfirmed.put(player, before);
        // The answer may come later: an older one, or one for a player who left, changes nothing.
        CompletableFuture<Boolean> answer;
        try {
            answer = display.update(player, hide, show);
        } catch (Throwable e) {
            Failures.throwIfFatal(e);
            mine.answered = true;
            throw e;
        }
        answer.whenComplete((shown, failure) -> latest.computeIfPresent(player, (key, current) -> {
            if (current == mine) {
                mine.answered = true;
                if (Boolean.TRUE.equals(shown)) {
                    hiddenByUs.put(player, hide);
                    unconfirmed.remove(player);
                    unshown.remove(player);
                } else if (unshown.add(player) && failure != null) {
                    log.error("Could not update the HUD of " + player.value(), failure);
                }
            }
            return current;
        }));
    }

    /** An update handed to the display, which may answer late or, from a stuck world, never. */
    private static final class Sent {
        private final Set<HudPart> hide;
        private final Set<HudPart> show;
        private final Instant at;
        private volatile boolean answered;

        private Sent(Set<HudPart> hide, Set<HudPart> show, Instant at) {
            this.hide = hide;
            this.show = show;
            this.at = at;
        }

        private boolean same(Set<HudPart> otherHide, Set<HudPart> otherShow) {
            return hide.equals(otherHide) && show.equals(otherShow);
        }
    }

    /** The last update was not shown, so it has to be made again. */
    boolean unshown(PlayerId player) {
        return unshown.contains(player);
    }

    private void applyElements(PlayerId player) {
        for (HudElement element : elements()) {
            Session[] here = {null};
            boolean[] visible = {false};
            whileHere(player, session -> {
                visible[0] = isVisible(player, element.id());
                Boolean before = shownElements
                        .computeIfAbsent(player, key -> new HashMap<>())
                        .put(element.id(), visible[0]);
                if (before == null ? visible[0] : before != visible[0]) {
                    here[0] = session;
                }
            });
            // The mod is called outside the lock: it may wait for a world that waits for this player.
            if (here[0] == null || here[0].left) {
                continue;
            }
            try {
                (visible[0] ? element.onShow() : element.onHide()).accept(player);
            } catch (Throwable e) {
                log.error("The HUD " + element.id() + " failed to " + (visible[0] ? "show" : "hide"), e);
                Failures.throwIfFatal(e);
            }
        }
    }

    public void contextChanged(PlayerId player) {
        applyParts(player);
    }

    public boolean hasSituationRules() {
        return !contextRules.get().isEmpty();
    }

    Optional<Boolean> situation(PlayerId player, HudPart part) {
        List<String> lines = contextRules.get();
        if (lines.isEmpty()) {
            return Optional.empty();
        }
        PlayerContext.Context now = context.current(player);
        Optional<Boolean> result = Optional.empty();
        for (String line : lines) {
            Optional<ContextRule> rule = ContextRule.parse(line);
            if (rule.isPresent() && rule.get().part() == part && rule.get().matches(now)) {
                result = Optional.of(rule.get().show());
            }
        }
        return result;
    }

    List<PlayerId> online() {
        return players.online().stream().map(PlayerInfo::id).toList();
    }
}
