package net.ofatech.controlcore.application.players;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.DeathRules;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.Worlds;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Result;

public final class PlayerDeathRules {

    static final String RULE = "players.death-rule";

    private final PlayerDirectory directory;
    private final PlayerRights guard;
    private final PlayerData data;
    private final ServerConfigEditor serverConfig;
    private final ChangeHistory history;
    private final PlayersChanges changes;
    private final Log log;
    private final Set<PlayerId> warned = ConcurrentHashMap.newKeySet();

    public PlayerDeathRules(
            PlayerDirectory directory,
            PlayerRights guard,
            PlayerData data,
            ServerConfigEditor serverConfig,
            ChangeHistory history,
            PlayersChanges changes,
            Log log) {
        this.directory = directory;
        this.guard = guard;
        this.data = data;
        this.serverConfig = serverConfig;
        this.history = history;
        this.changes = changes;
        this.log = log;
    }

    private static Result<DeathRule> rule(
            String choice, Optional<String> items, Optional<String> wear, DeathRule leftOut) {
        String wanted = PlayerDirectory.clean(choice);
        Optional<DeathRule.Choice> found = Arrays.stream(DeathRule.Choice.values())
                .filter(candidate -> candidate.id().equalsIgnoreCase(wanted))
                .findFirst();
        if (found.isEmpty()) {
            return Result.failure(PlayerErrors.badChoice(Arrays.stream(DeathRule.Choice.values())
                    .map(DeathRule.Choice::id)
                    .collect(Collectors.joining(", "))));
        }
        if (found.get() != DeathRule.Choice.CUSTOM) {
            return items.isPresent() || wear.isPresent()
                    ? Result.failure(PlayerErrors.percentNeedsCustom())
                    : Result.success(new DeathRule(found.get(), 0, 0));
        }
        try {
            return Result.success(DeathRule.custom(percent(items, leftOut.items()), percent(wear, leftOut.wear())));
        } catch (IllegalArgumentException e) {
            return Result.failure(PlayerErrors.badPercent());
        }
    }

    private static int percent(Optional<String> text, int otherwise) {
        return text.map(value -> Integer.parseInt(value.strip())).orElse(otherwise);
    }

    public DeathRule of(PlayerId id) {
        Optional<String> stored = data.get(id, RULE);
        Optional<DeathRule> rule = stored.flatMap(DeathRule::parse);
        if (stored.isPresent() && rule.isEmpty() && warned.add(id)) {
            log.warn("Ignored the saved death rule of " + id + ": it is not a death rule; using the default");
        }
        return rule.orElse(DeathRule.DEFAULT);
    }

    DeathRules.Outcome outcome(PlayerId id, String world, boolean gameKeepsItems) {
        return DeathRules.resolve(
                of(id),
                configured(path -> ServerConfigEditor.worldIdOf(world, path)),
                configured(ServerConfigEditor::idOf),
                gameKeepsItems);
    }

    String now(PlayerId id, Optional<String> world, Translator tr) {
        String place = world.orElse("");
        DeathRules.Outcome outcome = outcome(id, place, false);
        return tr.t(
                "controlcore.players.death_rule.now." + outcome.source().name().toLowerCase(Locale.ROOT),
                "rule",
                shown(outcome.rule(), tr),
                "world",
                place);
    }

    private DeathRule configured(Function<String, SettingId> ids) {
        String choice = value(ids.apply(Worlds.DEATH_RULE));
        String encoded = choice.equals(DeathRule.Choice.CUSTOM.id())
                ? choice + ":" + value(ids.apply(Worlds.DEATH_ITEMS_LOST)) + ":"
                        + value(ids.apply(Worlds.DEATH_GEAR_WEAR))
                : choice;
        return DeathRule.parse(encoded).orElse(DeathRule.DEFAULT);
    }

    private String value(SettingId id) {
        var read = serverConfig.read(id, Optional.empty());
        return read.isSuccess() ? read.value().value() : "";
    }

    CompletableFuture<Result<DeathRule>> read(Optional<PlayerId> who, String player) {
        if (!guard.mayInspect(who)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.forbidden()));
        }
        return directory.withPlayer(player, id -> PlayerDirectory.completed(Result.success(of(id))));
    }

    CompletableFuture<Result<String>> set(Optional<PlayerId> who, String player, DeathRule rule, Translator tr) {
        if (!guard.mayChangeDeathRules(who)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.adminsOnly()));
        }
        return directory.resolve(player, id -> set(who, id, rule, tr));
    }

    CompletableFuture<Result<String>> set(
            Optional<PlayerId> who,
            String player,
            String choice,
            Optional<String> items,
            Optional<String> wear,
            Translator tr) {
        Result<DeathRule> valid = rule(choice, items, wear, DeathRule.CUSTOM_START);
        if (valid.isFailure()) {
            return PlayerDirectory.completed(Result.failure(valid.error()));
        }
        if (!guard.mayChangeDeathRules(who)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.adminsOnly()));
        }
        return directory.resolve(player, id -> {
            DeathRule saved = of(id);
            DeathRule leftOut = saved.choice() == DeathRule.Choice.CUSTOM ? saved : DeathRule.CUSTOM_START;
            return set(who, id, rule(choice, items, wear, leftOut).value(), tr);
        });
    }

    Result<String> set(Optional<PlayerId> who, PlayerId id, DeathRule rule, Translator tr) {
        if (!guard.mayChangeDeathRules(who)) {
            return Result.failure(PlayerErrors.adminsOnly());
        }
        String name = directory.nameOf(id);
        Optional<DeathRule> before = store(id, rule);
        if (before.isEmpty()) {
            return Result.failure(PlayerErrors.nothingToDo(
                    "controlcore.errors.players.death_rule_unchanged",
                    "{player} already has that death rule ({rule}).",
                    "player",
                    name,
                    "rule",
                    shown(rule, tr)));
        }
        history.record(
                Kind.PLAYER,
                PlayerChange.DEATH_RULE.target(id, name),
                before.get().encode(),
                rule.encode(),
                false);
        changes.fire();
        return Result.success(tr.t("controlcore.players.death_rule.set", "player", name, "rule", shown(rule, tr)));
    }

    /** Returns the rule it replaced, or empty when nothing changed. */
    private synchronized Optional<DeathRule> store(PlayerId id, DeathRule rule) {
        DeathRule before = of(id);
        if (before.equals(rule)) {
            return Optional.empty();
        }
        if (rule.equals(DeathRule.DEFAULT)) {
            data.remove(id, RULE);
        } else {
            data.put(id, RULE, rule.encode());
        }
        data.flush();
        return Optional.of(before);
    }

    Result<String> restore(Optional<PlayerId> who, PlayerId id, String old, Translator tr) {
        return DeathRule.parse(old)
                .map(rule -> set(who, id, rule, tr))
                .orElseGet(() -> Result.failure(PlayerErrors.failed()));
    }

    static String shown(String encoded, Translator tr) {
        return DeathRule.parse(encoded).map(rule -> shown(rule, tr)).orElse(encoded);
    }

    static String shown(DeathRule rule, Translator tr) {
        return rule.choice() == DeathRule.Choice.CUSTOM
                ? tr.t("controlcore.players.death_rule.custom", "items", rule.items(), "wear", rule.wear())
                : tr.t("controlcore.death.choice." + rule.choice().id());
    }
}
