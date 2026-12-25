package net.ofatech.controlcore.application.hud;

import com.google.auto.service.AutoService;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.HudApi;
import net.ofatech.controlcore.api.Setting;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.domain.event.SettingChanged;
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
    private final Map<PlayerId, Object> latest = new ConcurrentHashMap<>();
    private final Set<PlayerId> unshown = ConcurrentHashMap.newKeySet();
    private final Map<PlayerId, Map<SettingId, Boolean>> shownElements = new ConcurrentHashMap<>();
    private final PlayerContext context;
    private final Setting<List<String>> contextRules;

    public HudService(SettingsRegistry settings, HudDisplay display, Players players, PlayerContext context, Log log) {
        this.settings = settings;
        this.display = display;
        this.players = players;
        this.context = context;
        this.log = log;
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
        boolean changed = hidden ? hiddenAll.add(player) : hiddenAll.remove(player);
        if (changed) {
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
                } catch (RuntimeException e) {
                    log.error("Could not update the HUD of " + player.name(), e);
                }
            });
        } else if (NAMESPACE.equals(id.namespace()) && id.key().startsWith(PART_PREFIX)) {
            change.player().ifPresent(this::applyParts);
        } else if (elements.values().stream()
                .anyMatch(element -> element.preferenceId().equals(id))) {
            change.player().ifPresent(this::applyElements);
        }
    }

    void forget(PlayerId player) {
        hiddenAll.remove(player);
        hiddenByUs.remove(player);
        unconfirmed.remove(player);
        latest.remove(player);
        unshown.remove(player);
        shownElements.remove(player);
    }

    private void applyParts(PlayerId player) {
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
        Object mine = new Object();
        latest.put(player, mine);
        if (hide.isEmpty() && show.isEmpty()) {
            unshown.remove(player);
            return;
        }
        before.addAll(hide);
        unconfirmed.put(player, before);
        // The answer may come later: an older one, or one for a player who left, changes nothing.
        display.update(player, hide, show)
                .whenComplete((shown, failure) -> latest.computeIfPresent(player, (key, now) -> {
                    if (now == mine) {
                        if (Boolean.TRUE.equals(shown)) {
                            hiddenByUs.put(player, hide);
                            unconfirmed.remove(player);
                            unshown.remove(player);
                        } else if (unshown.add(player) && failure != null) {
                            log.error("Could not update the HUD of " + player.value(), failure);
                        }
                    }
                    return now;
                }));
    }

    /** The last update was not shown, so it has to be made again. */
    boolean unshown(PlayerId player) {
        return unshown.contains(player);
    }

    private void applyElements(PlayerId player) {
        Map<SettingId, Boolean> shown = shownElements.computeIfAbsent(player, key -> new HashMap<>());
        for (HudElement element : elements()) {
            boolean visible = isVisible(player, element.id());
            Boolean before = shown.put(element.id(), visible);
            if (before != null && before == visible) {
                continue;
            }
            if (before == null && !visible) {
                continue;
            }
            try {
                (visible ? element.onShow() : element.onHide()).accept(player);
            } catch (RuntimeException e) {
                log.error("The HUD " + element.id() + " failed to " + (visible ? "show" : "hide"), e);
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
