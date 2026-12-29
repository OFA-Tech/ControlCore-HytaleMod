package net.ofatech.controlcore.application.automation;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.ActionContext;
import net.ofatech.controlcore.api.AutomationAction;
import net.ofatech.controlcore.application.backups.BackupService;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.maintenance.MaintenanceService;
import net.ofatech.controlcore.application.restart.RestartService;
import net.ofatech.controlcore.application.serverconfig.ServerConfigEditor;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.application.settings.SettingsRegistry;
import net.ofatech.controlcore.application.snapshot.ProfileService;
import net.ofatech.controlcore.application.text.CommonErrors;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.automation.ActionKind;
import net.ofatech.controlcore.domain.model.automation.AutomationView;
import net.ofatech.controlcore.domain.model.automation.ConditionKind;
import net.ofatech.controlcore.domain.model.automation.CronExpression;
import net.ofatech.controlcore.domain.model.automation.Rule;
import net.ofatech.controlcore.domain.model.automation.Trigger;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Source;
import net.ofatech.controlcore.domain.model.settings.SettingId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.AutomationRuleStore;
import net.ofatech.controlcore.domain.ports.game.ChatGate;
import net.ofatech.controlcore.domain.ports.game.CommandGate;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.domain.ports.game.Permissions;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.ports.system.ServerHealth;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class AutomationService implements CommandGate.Observer {

    static final int MAX_RULES = 100;
    /** At most 20 rules may watch chat (of the 100), so a chat line never costs much. */
    static final int MAX_RULES_PER_INPUT_TRIGGER = 20;

    static final int MAX_NAME = 40;
    static final int MAX_TEXT = 256;
    static final int MAX_COOLDOWN = 86_400;
    static final int TOAST_SECONDS = 6;

    record Leveled(net.ofatech.controlcore.domain.model.hud.ToastLevel level, String text) {

        static Leveled of(String text) {
            int colon = text.indexOf(':');
            if (colon > 0) {
                var level = net.ofatech.controlcore.domain.model.hud.ToastLevel.of(text.substring(0, colon));
                if (level.isPresent()) {
                    return new Leveled(level.get(), text.substring(colon + 1).strip());
                }
            }
            return new Leveled(net.ofatech.controlcore.domain.model.hud.ToastLevel.INFO, text.strip());
        }
    }

    record HudText(String title, String body, int minutes) {

        static HudText toast(String text) {
            int bar = text.indexOf('|');
            return new HudText(
                    bar < 0 ? "" : text.substring(0, bar).strip(),
                    (bar < 0 ? text : text.substring(bar + 1)).strip(),
                    0);
        }

        static HudText warning(String text) {
            int bar = text.lastIndexOf('|');
            if (bar >= 0 && text.substring(bar + 1).strip().matches("\\d{1,4}")) {
                return new HudText(
                        "",
                        text.substring(0, bar).strip(),
                        Integer.parseInt(text.substring(bar + 1).strip()));
            }
            return new HudText("", text.strip(), 0);
        }
    }

    public static final int MAX_ACTIONS = 8;

    static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("H:mm");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    private static final ThreadLocal<Boolean> RUNNING = ThreadLocal.withInitial(() -> false);

    public record Fired(
            Optional<PlayerInfo> player,
            Optional<String> world,
            Map<String, String> variables,
            Optional<PlayerId> commandSender) {

        public Fired(Optional<PlayerInfo> player, Optional<String> world, Map<String, String> variables) {
            this(player, world, variables, Optional.empty());
        }

        static Fired none() {
            return new Fired(Optional.empty(), Optional.empty(), Map.of());
        }
    }

    private final AutomationRuleStore store;
    private final AutomationSettings settings;
    private final ActionRegistry actions;
    private final SessionService sessions;
    private final NotificationService notifications;
    private final ChangeRecorder history;
    private final CommandRunner commands;
    private final CommandPaths commandPaths;
    private final ProfileService profiles;
    private final SettingsRegistry registry;
    private final ServerConfigEditor serverConfig;
    private final SettingPermissionPolicy policy;
    private final Permissions permissions;
    private final Players players;
    private final ServerHealth health;
    private final Clock clock;
    private final Texts texts;
    private final Log log;
    private final Recipients recipients;
    private final ServerPlaceholders serverValues;
    private final MaintenanceService maintenance;
    private final AnnouncementService announcements;
    private final BackupService backups;
    private final RestartService restart;
    private final Scheduler scheduler;
    private final ChatGate chatGate;
    private final DeathGate deathGate;

    /** Timed rules that fell due and have not started, each once. */
    private final Map<String, Due> waiting = new LinkedHashMap<>();

    private boolean working;
    private volatile boolean stopped;
    private volatile Step step;

    private static final Duration STUCK_AFTER = Duration.ofSeconds(10);

    private final Map<String, Instant> lastRun = new ConcurrentHashMap<>();
    private final Map<String, Instant> timerStart = new ConcurrentHashMap<>();
    private final Map<String, LocalDate> dailyDone = new ConcurrentHashMap<>();
    private final Map<String, LocalDateTime> cronDone = new ConcurrentHashMap<>();
    private final Set<Below> below = ConcurrentHashMap.newKeySet();
    /** Run timestamps per rule (across all players) for the loop breaker. */
    private final Map<String, List<Instant>> ruleRuns = new ConcurrentHashMap<>();
    /** Rules the breaker turned off; reset when an admin turns a rule back on. */
    private final Set<String> tripped = ConcurrentHashMap.newKeySet();
    /** Death events from the world thread, bounded; drained by the automation worker, never blocking the world thread. */
    private static final int DEATH_QUEUE = 100;

    private final ArrayDeque<DeathGate.DeathEvent> deathQueue = new ArrayDeque<>();
    /** When the death queue-full warning was last told, at most once a minute. */
    private volatile Instant lastQueueWarning;
    /** The enabled player-dies rules, rebuilt on every write: the world thread must not wait on the store. */
    private volatile List<Rule> deathRules = List.of();
    /** Unique keys for death events queued to {@link #waiting}. */
    private final AtomicLong deathSequence = new AtomicLong();
    /** Chat lines from the chat thread, bounded; drained by the automation worker, never blocking the chat thread. */
    private static final int CHAT_QUEUE = 100;

    private final ArrayDeque<ChatEvent> chatQueue = new ArrayDeque<>();
    /** When the chat queue-full warning was last told, at most once a minute. */
    private volatile Instant lastChatQueueWarning;
    /** A chat rule with the words it watches, ready for the chat thread to match without the store. */
    private record ChatRule(Rule rule, Set<String> words) {}

    /** A chat rule that matched a line, with the word that matched it, ready for the worker to run. */
    private record MatchedRule(Rule rule, String word) {}

    /** A line the chat thread saw, with the rules it matched and the line's words (matched before the line is
     *  cut to 200 characters), ready for the worker to run. */
    private record ChatEvent(
            PlayerId player, String name, String text, Set<String> words, List<MatchedRule> matching) {}

    /** The enabled player-chats rules, rebuilt on every write: the chat thread must not wait on the store. */
    private volatile List<ChatRule> chatRules = List.of();
    /** Unique keys for chat events queued to {@link #waiting}. */
    private final AtomicLong chatSequence = new AtomicLong();

    private static final int COMMAND_QUEUE = 100;
    private final ArrayDeque<CommandEvent> commandQueue = new ArrayDeque<>();
    private volatile List<Rule> commandRules = List.of();
    private boolean commandQueueOverflow;
    private Instant lastCommandQueueWarning;
    private long commandSequence;

    private record CommandEvent(
            PlayerId sender, String name, Optional<String> world, String path, List<String> rules) {}

    private record Below(String rule, String world) {}

    private int previousOnline = -1;

    public AutomationService(
            AutomationRuleStore store,
            AutomationSettings settings,
            ActionRegistry actions,
            SessionService sessions,
            NotificationService notifications,
            ChangeRecorder history,
            CommandRunner commands,
            ProfileService profiles,
            SettingsRegistry registry,
            ServerConfigEditor serverConfig,
            SettingPermissionPolicy policy,
            Permissions permissions,
            Players players,
            ServerHealth health,
            Clock clock,
            Texts texts,
            Log log,
            Recipients recipients,
            ServerPlaceholders serverValues,
            MaintenanceService maintenance,
            AnnouncementService announcements,
            BackupService backups,
            RestartService restart,
            Scheduler scheduler,
            ChatGate chatGate,
            DeathGate deathGate,
            CommandGate commandGate,
            CommandPaths commandPaths) {
        this.scheduler = scheduler;
        this.backups = backups;
        this.restart = restart;
        this.recipients = recipients;
        this.serverValues = serverValues;
        this.maintenance = maintenance;
        this.announcements = announcements;
        this.store = store;
        this.settings = settings;
        this.actions = actions;
        this.sessions = sessions;
        this.notifications = notifications;
        this.history = history;
        this.commands = commands;
        this.profiles = profiles;
        this.registry = registry;
        this.serverConfig = serverConfig;
        this.policy = policy;
        this.permissions = permissions;
        this.players = players;
        this.health = health;
        this.clock = clock;
        this.texts = texts;
        this.log = log;
        this.chatGate = chatGate;
        this.deathGate = deathGate;
        this.commandPaths = commandPaths;
        deathGate.observe(this::death);
        chatGate.observe(this::chat);
        commandGate.observe(this);
        actions.listen((id, fired) -> fire(
                Trigger.MOD_TRIGGER,
                fired.player().flatMap(players::find),
                fired.player().flatMap(sessions::world),
                fired.variables(),
                id));
        restart.listen(new RestartService.Listener() {
            @Override
            public void started(Duration delay, String reason) {
                fire(
                        Trigger.RESTART_STARTED,
                        Optional.empty(),
                        Optional.empty(),
                        Map.of("seconds", Long.toString(delay.toSeconds()), "reason", reason),
                        "");
            }

            @Override
            public void stopping() {
                fire(Trigger.SERVER_STOPPING, Optional.empty(), Optional.empty(), Map.of(), "");
            }
        });
        rebuildEventRules();
    }

    private void rebuildDeathRules() {
        deathRules = store.all().stream()
                .filter(rule -> rule.enabled() && rule.trigger() == Trigger.PLAYER_DIES)
                .toList();
    }

    /** The enabled chat rules with their words pre-split, so the chat thread never touches the store. */
    private void rebuildChatRules() {
        chatRules = store.all().stream()
                .filter(rule -> rule.enabled() && rule.trigger() == Trigger.PLAYER_CHATS)
                .map(rule -> new ChatRule(rule, wordsOf(rule.triggerValue())))
                .toList();
    }

    private void rebuildEventRules() {
        rebuildDeathRules();
        rebuildChatRules();
        commandRules = store.all().stream()
                .filter(rule -> rule.enabled() && rule.trigger() == Trigger.COMMAND_RUN)
                .limit(MAX_RULES_PER_INPUT_TRIGGER)
                .toList();
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public boolean mayOpen(Optional<PlayerId> who) {
        return mayManage(who) || announcements.mayManage(who);
    }

    public List<Rule> rules() {
        return store.all();
    }

    public void onJoin(PlayerInfo player, boolean first) {
        Optional<String> world = sessions.world(player.id());
        fire(Trigger.JOIN, Optional.of(player), world, Map.of(), "");
        if (first) {
            fire(Trigger.FIRST_JOIN, Optional.of(player), world, Map.of(), "");
        }
    }

    public void onLeave(PlayerInfo player, Optional<String> world) {
        fire(Trigger.LEAVE, Optional.of(player), world, Map.of(), "");
    }

    public void onCombat(PlayerInfo player, boolean entered) {
        fire(
                entered ? Trigger.COMBAT_ENTER : Trigger.COMBAT_LEAVE,
                Optional.of(player),
                sessions.world(player.id()),
                Map.of(),
                "");
    }

    public void onWorld(PlayerInfo player, String world) {
        fire(Trigger.WORLD_ENTER, Optional.of(player), Optional.of(world), Map.of(), world);
    }

    public void onSetting(SettingId id, String before, String after) {
        fire(
                Trigger.SETTING_CHANGED,
                Optional.empty(),
                Optional.empty(),
                Map.of("setting", id.toString(), "old", before, "value", after),
                id.toString());
    }

    /**
     * Timed rules run on a thread of their own, one after another, because an action can be another mod's code and may
     * wait. Only their built-in actions take turns with the other timers.
     */
    public void tick() {
        boolean begin;
        synchronized (this) {
            for (Due next : due()) {
                waiting.putIfAbsent(next.rule().id() + "@" + next.fired().world(), next);
            }
            for (Due due : working ? List.<Due>of() : drainDeaths()) {
                waiting.putIfAbsent(deathKey(due), due);
            }
            for (Due due : working ? List.<Due>of() : drainChats()) {
                waiting.putIfAbsent(chatKey(due), due);
            }
            for (Due due : working ? List.<Due>of() : drainCommands()) {
                waiting.put(due.rule().id() + "@command@" + ++commandSequence, due);
            }
            warnCommandQueueOverflow();
            warnIfStuck();
            begin = !working && !waiting.isEmpty();
            working |= begin;
        }
        if (begin) {
            startWork();
        }
    }

    public synchronized void stop() {
        stopped = true;
        waiting.clear();
        synchronized (commandQueue) {
            commandQueue.clear();
        }
    }

    private void work() {
        boolean done = false;
        try {
            for (Due next = take(); next != null; next = take()) {
                runAlone(next.rule(), next.fired(), true);
            }
            done = true;
        } finally {
            if (!done) {
                synchronized (this) {
                    working = false;
                }
            }
        }
    }

    /** The next rule as it is now, or nothing, which ends the work. */
    private synchronized Due take() {
        var next = waiting.values().iterator();
        while (!stopped && settings.on() && next.hasNext()) {
            Due due = next.next();
            next.remove();
            boolean command = due.rule().trigger() == Trigger.COMMAND_RUN;
            String path = due.fired().variables().get("command");
            for (Rule rule : store.all()) {
                if (rule.id().equals(due.rule().id())
                        && rule.enabled()
                        && rule.trigger() == due.rule().trigger()
                        && (command
                                ? matchesCommand(rule, path)
                                : rule.triggerValue().equals(due.rule().triggerValue()))) {
                    if (!command) {
                        return new Due(rule, due.fired());
                    }
                    Fired fired = due.fired();
                    return new Due(
                            rule,
                            new Fired(
                                    fired.commandSender().flatMap(players::find),
                                    fired.world(),
                                    fired.variables(),
                                    fired.commandSender()));
                }
            }
        }
        waiting.clear();
        working = false;
        return null;
    }

    private void warnIfStuck() {
        Step current = step;
        if (current != null && !current.told && !clock.now().isBefore(current.since.plus(STUCK_AFTER))) {
            current.told = true;
            log.warn("Automation rule " + current.rule + " has not finished its " + current.kind
                    + " action; other timed rules wait for it");
        }
    }

    private record Due(Rule rule, Fired fired) {}

    /** The action the timed work is in. */
    private static final class Step {
        private final String rule;
        private final String kind;
        private final Instant since;
        private boolean told;

        private Step(String rule, String kind, Instant since) {
            this.rule = rule;
            this.kind = kind;
            this.since = since;
        }
    }

    /** Only decides. */
    private synchronized List<Due> due() {
        List<Due> due = new ArrayList<>();
        if (!settings.on()) {
            previousOnline = -1;
            waiting.clear();
            return due;
        }
        Instant now = clock.now();
        LocalDateTime local = LocalDateTime.ofInstant(now, ZoneId.systemDefault());
        int online = players.online().size();
        List<ServerHealth.WorldHealth> worlds = health.worlds();
        // A world that is gone has crossed back: when it returns below the limit, that is a new fall.
        below.removeIf(key -> worlds.stream().noneMatch(world -> world.name().equals(key.world())));
        for (Rule rule : store.all()) {
            if (!rule.enabled()) {
                continue;
            }
            switch (rule.trigger()) {
                case EVERY_MINUTES ->
                    minutes(rule.triggerValue()).ifPresent(minutes -> {
                        Instant start = timerStart.computeIfAbsent(rule.id(), id -> now);
                        if (!now.isBefore(start.plus(Duration.ofMinutes(minutes)))) {
                            timerStart.put(rule.id(), now);
                            due.add(new Due(rule, Fired.none()));
                        }
                    });
                case DAILY_AT ->
                    clockTime(rule.triggerValue()).ifPresent(time -> {
                        LocalDate today = local.toLocalDate();
                        boolean passed = !local.toLocalTime().isBefore(time);
                        LocalDate done =
                                dailyDone.computeIfAbsent(rule.id(), id -> passed ? today : today.minusDays(1));
                        if (passed && done.isBefore(today)) {
                            dailyDone.put(rule.id(), today);
                            due.add(new Due(rule, Fired.none()));
                        }
                    });
                case CRON ->
                    CronExpression.parse(rule.triggerValue()).ifPresent(cron -> {
                        LocalDateTime minute = local.truncatedTo(ChronoUnit.MINUTES);
                        if (cron.matches(minute) && !minute.equals(cronDone.get(rule.id()))) {
                            cronDone.put(rule.id(), minute);
                            due.add(new Due(rule, Fired.none()));
                        }
                    });
                case TPS_BELOW ->
                    number(rule.triggerValue(), 1, 60).ifPresent(limit -> {
                        for (ServerHealth.WorldHealth world : worlds) {
                            long tps = Math.round(effectiveTps(world));
                            Below key = new Below(rule.id(), world.name());
                            if (world.ticking() && !world.paused() && tps < limit) {
                                if (below.add(key)) {
                                    due.add(new Due(
                                            rule,
                                            new Fired(
                                                    Optional.empty(),
                                                    Optional.of(world.name()),
                                                    Map.of("tps", Long.toString(tps)))));
                                }
                            } else {
                                below.remove(key);
                            }
                        }
                    });
                case ONLINE_REACHES ->
                    number(rule.triggerValue(), 1, 100_000).ifPresent(count -> {
                        if (previousOnline >= 0 && previousOnline < count && online >= count) {
                            due.add(new Due(rule, Fired.none()));
                        }
                    });
                case SERVER_EMPTY -> {
                    if (previousOnline > 0 && online == 0) {
                        due.add(new Due(rule, Fired.none()));
                    }
                }
                default -> {}
            }
        }
        previousOnline = online;
        return due;
    }

    void fire(
            Trigger trigger,
            Optional<PlayerInfo> player,
            Optional<String> world,
            Map<String, String> variables,
            String subject) {
        if (RUNNING.get() || !settings.on()) {
            return;
        }
        for (Rule rule : store.all()) {
            if (rule.enabled() && !tripped.contains(rule.id()) && rule.trigger() == trigger && matches(rule, subject)) {
                runAlone(rule, new Fired(player, world, variables), false);
            }
        }
    }

    /** The world thread just observed a death: enqueue it, never block. Full drops the oldest and warns once a minute. */
    public void death(DeathGate.DeathEvent event) {
        // The cooldown is read before queueing, so one player dying repeatedly does not fill the queue.
        if (deathRules.stream().allMatch(rule -> tripped.contains(rule.id()) || onCooldown(rule, event.player()))) {
            return;
        }
        synchronized (deathQueue) {
            if (deathQueue.size() >= DEATH_QUEUE) {
                deathQueue.removeFirst();
                Instant now = clock.now();
                if (lastQueueWarning == null || now.isAfter(lastQueueWarning.plusSeconds(60))) {
                    lastQueueWarning = now;
                    log.warn("Automation death queue is full; older deaths are dropped.");
                }
            }
            deathQueue.addLast(event);
        }
    }

    /** Peek at the cooldown without claiming: true if the rule would not run for the player now. */
    private boolean onCooldown(Rule rule, PlayerId player) {
        int cooldown = rule.cooldownSeconds();
        if (isNewTrigger(rule.trigger()) && cooldown < 1) {
            cooldown = 1;
        }
        if (cooldown <= 0) {
            return false;
        }
        Instant last = lastRun.get(rule.id() + ":" + player);
        return last != null && clock.now().isBefore(last.plusSeconds(cooldown));
    }

    /** Drains deaths the world thread observed and returns worker dues for the rules as they are now. */
    private List<Due> drainDeaths() {
        List<DeathGate.DeathEvent> events = new ArrayList<>();
        synchronized (deathQueue) {
            DeathGate.DeathEvent event;
            while ((event = deathQueue.pollFirst()) != null) {
                events.add(event);
            }
        }
        if (events.isEmpty()) {
            return List.of();
        }
        List<Due> dues = new ArrayList<>();
        for (DeathGate.DeathEvent event : events) {
            Optional<PlayerInfo> player = players.find(event.player());
            // The name is captured on the world thread, so it survives the player leaving.
            Map<String, String> variables = Map.of(
                    "player", event.playerName(),
                    "world", event.world(),
                    "cause", event.cause(),
                    "killer", event.killer());
            for (Rule rule : store.all()) {
                if (!rule.enabled() || tripped.contains(rule.id()) || rule.trigger() != Trigger.PLAYER_DIES) {
                    continue;
                }
                dues.add(new Due(rule, new Fired(player, Optional.of(event.world()), variables)));
            }
        }
        return dues;
    }

    private String deathKey(Due due) {
        return due.rule().id() + "@death@" + deathSequence.incrementAndGet();
    }

    /** The chat thread just saw a public line: match it against the enabled rules on the full text, then enqueue
     *  only matches; the stored line is cut only for what {message} shows. */
    public void chat(PlayerId sender, String name, String text) {
        if (chatRules.isEmpty()) {
            return;
        }
        Set<String> words = wordsOf(text);
        List<MatchedRule> matching = new ArrayList<>();
        for (ChatRule rule : chatRules) {
            if (tripped.contains(rule.rule().id()) || onCooldown(rule.rule(), sender)) {
                continue;
            }
            String word = matchedWord(rule.words(), words);
            if (word == null && !rule.rule().triggerValue().isBlank()) {
                continue;
            }
            matching.add(new MatchedRule(rule.rule(), word == null ? "" : word));
        }
        if (matching.isEmpty()) {
            return;
        }
        String line = cutToTwoHundred(text);
        synchronized (chatQueue) {
            if (chatQueue.size() >= CHAT_QUEUE) {
                chatQueue.removeFirst();
                Instant now = clock.now();
                if (lastChatQueueWarning == null || now.isAfter(lastChatQueueWarning.plusSeconds(60))) {
                    lastChatQueueWarning = now;
                    log.warn("Automation chat queue is full; older lines are dropped.");
                }
            }
            chatQueue.addLast(new ChatEvent(sender, name, line, words, matching));
        }
    }

    /** Drains chat lines the chat thread observed and returns worker dues for the rules as they are now. */
    private List<Due> drainChats() {
        List<ChatEvent> events = new ArrayList<>();
        synchronized (chatQueue) {
            ChatEvent event;
            while ((event = chatQueue.pollFirst()) != null) {
                events.add(event);
            }
        }
        if (events.isEmpty()) {
            return List.of();
        }
        Map<String, Rule> current = store.all().stream()
                .filter(rule -> rule.trigger() == Trigger.PLAYER_CHATS)
                .collect(Collectors.toMap(
                        Rule::id, rule -> rule, (existing, replacement) -> replacement, LinkedHashMap::new));
        List<Due> dues = new ArrayList<>();
        for (ChatEvent event : events) {
            Optional<PlayerInfo> player = players.find(event.player());
            Optional<String> world = sessions.world(event.player());
            Map<String, String> base = new HashMap<>();
            base.put("player", event.name());
            base.put("world", world.orElse(""));
            base.put("message", event.text());
            Set<String> words = event.words();
            for (MatchedRule matched : event.matching()) {
                // Look the rule up again: deleted, switched off, tripped or changed since it was queued.
                Rule rule = current.get(matched.rule().id());
                if (rule == null || !rule.enabled() || tripped.contains(rule.id())) {
                    continue;
                }
                String word = matchedWord(wordsOf(rule.triggerValue()), words);
                if (word == null && !rule.triggerValue().isBlank()) {
                    continue; // edited so it no longer matches this line
                }
                Map<String, String> ruleVariables = new HashMap<>(base);
                ruleVariables.put("word", word == null ? "" : word);
                dues.add(new Due(rule, new Fired(player, world, ruleVariables)));
            }
        }
        return dues;
    }

    private String chatKey(Due due) {
        return due.rule().id() + "@chat@" + chatSequence.incrementAndGet();
    }

    @Override
    public boolean watching() {
        return !stopped && !RUNNING.get() && !commandRules.isEmpty();
    }

    @Override
    public void ran(PlayerId sender, String name, String path) {
        if (!watching() || actions.privateCommand(path)) {
            return;
        }
        List<String> matching = commandRules.stream()
                .filter(rule -> CommandPaths.covers(rule.triggerValue(), path)
                        && !tripped.contains(rule.id())
                        && !onCooldown(rule, sender))
                .map(Rule::id)
                .toList();
        if (matching.isEmpty()) {
            return;
        }
        CommandEvent event = new CommandEvent(sender, name, sessions.world(sender), path, matching);
        synchronized (commandQueue) {
            if (stopped) {
                return;
            }
            if (commandQueue.size() == COMMAND_QUEUE) {
                commandQueue.removeFirst();
                commandQueueOverflow = true;
            }
            commandQueue.addLast(event);
        }
    }

    private void warnCommandQueueOverflow() {
        synchronized (commandQueue) {
            if (!commandQueueOverflow) {
                return;
            }
            commandQueueOverflow = false;
        }
        Instant now = clock.now();
        if (lastCommandQueueWarning == null || !now.isBefore(lastCommandQueueWarning.plusSeconds(60))) {
            lastCommandQueueWarning = now;
            log.warn("Automation command queue is full; older entries are dropped.");
        }
    }

    private List<Due> drainCommands() {
        List<CommandEvent> events;
        synchronized (commandQueue) {
            if (commandQueue.isEmpty()) {
                return List.of();
            }
            events = List.copyOf(commandQueue);
            commandQueue.clear();
        }
        List<Rule> current = commandRules;
        List<Due> dues = new ArrayList<>();
        for (CommandEvent event : events) {
            Fired fired = new Fired(
                    Optional.empty(),
                    event.world(),
                    Map.of("player", event.name(), "world", event.world().orElse(""), "command", event.path()),
                    Optional.of(event.sender()));
            for (Rule rule : current) {
                if (event.rules().contains(rule.id()) && matchesCommand(rule, event.path())) {
                    dues.add(new Due(rule, fired));
                }
            }
        }
        return dues;
    }

    private boolean matchesCommand(Rule rule, String path) {
        return !tripped.contains(rule.id())
                && !actions.privateCommand(path)
                && CommandPaths.covers(rule.triggerValue(), path);
    }

    /** Cut a line to 200 characters without splitting a surrogate pair, so an emoji at the cut stays whole. */
    private static String cutToTwoHundred(String text) {
        int limit = NotificationService.MAX_TEXT;
        if (text.length() <= limit) {
            return text;
        }
        if (Character.isHighSurrogate(text.charAt(limit - 1))) {
            limit--;
        }
        return text.substring(0, limit);
    }

    /** The words of a line, lower-cased once, split on any white space or comma, with surrounding punctuation
     *  stripped so "help!" matches "help" and "olá" keeps its accented letters. Order is kept so {word} is the
     *  first match in the line. */
    private static Set<String> wordsOf(String text) {
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[\\s,]+"))
                .map(word -> word.replaceAll("^[^\\p{L}\\p{M}\\p{N}]+|[^\\p{L}\\p{M}\\p{N}]+$", ""))
                .filter(word -> !word.isEmpty())
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    /** The first word of the line the rule wants, in line order, or null when the rule wants words and none matched. */
    private static String matchedWord(Set<String> ruleWords, Set<String> words) {
        for (String word : words) {
            if (ruleWords.contains(word)) {
                return word;
            }
        }
        return null;
    }

    private void startWork() {
        boolean started = false;
        try {
            scheduler.runApart(this::work);
            started = true;
        } finally {
            if (!started) {
                synchronized (this) {
                    working = false;
                }
            }
        }
    }

    private void runAlone(Rule rule, Fired fired, boolean timed) {
        try {
            asAutomation(() -> runNow(rule, fired, false, timed));
        } catch (Throwable e) {
            log.error("Automation rule " + rule.name() + " failed", Failures.withoutText(e));
            Failures.throwIfFatal(e);
        }
    }

    /** Count a real run (cooldown already passed) for the loop breaker. */
    private void breakerCount(Rule rule, Instant now) {
        if (!isNewTrigger(rule.trigger()) || tripped.contains(rule.id())) {
            return;
        }
        List<Instant> times = ruleRuns.computeIfAbsent(rule.id(), k -> new CopyOnWriteArrayList<>());
        times.add(now);
        Instant cutoff = now.minusSeconds(60);
        times.removeIf(t -> t.isBefore(cutoff));
        if (times.size() > 60 && tripped.add(rule.id())) {
            breakerTrip(rule);
        }
    }

    /** A fresh count when an admin turns the rule back on; forget a deleted rule's entries. */
    void breakerReset(String ruleId) {
        ruleRuns.remove(ruleId);
        tripped.remove(ruleId);
    }

    /** Turns the rule off using the same lock-and-save path as the on/off switch. */
    private void breakerTrip(Rule rule) {
        synchronized (this) {
            List<Rule> rules = new ArrayList<>(store.all());
            boolean found = false;
            for (int i = 0; i < rules.size(); i++) {
                if (rules.get(i).id().equals(rule.id())) {
                    rules.set(i, rules.get(i).withEnabled(false));
                    found = true;
                    break;
                }
            }
            if (!found) {
                return;
            }
            if (!store.saveAll(rules)) {
                log.warn("Loop breaker turned off rule " + rule.name() + " but could not save it.");
            }
            rebuildEventRules();
        }
        history.record(Kind.AUTOMATION, rule.id(), "on", "turned off by the loop breaker", false);
        notifications.toAdmins(texts.forServer().t("controlcore.automation.breaker", "name", rule.name()));
        log.warn("Automation rule " + rule.name() + " turned off by the loop breaker.");
    }

    private static boolean matches(Rule rule, String subject) {
        String wanted = rule.triggerValue();
        return switch (rule.trigger()) {
            case WORLD_ENTER, SETTING_CHANGED -> wanted.isEmpty() || wanted.equalsIgnoreCase(subject);
            case MOD_TRIGGER -> wanted.equalsIgnoreCase(subject);
            default -> true;
        };
    }

    Result<String> run(Rule rule, Fired fired, boolean test) {
        return asAutomation(() -> runNow(rule, fired, test, false));
    }

    /** Covers the events sent after the lock too, so a rule never sets off another by its own changes. */
    private static <T> T asAutomation(Supplier<T> work) {
        boolean outer = RUNNING.get();
        RUNNING.set(true);
        try {
            return HeldChanges.during(work);
        } finally {
            RUNNING.set(outer);
        }
    }

    private static boolean playerLeft(Rule rule, Fired fired) {
        return fired.player().isEmpty() && isNewTrigger(rule.trigger());
    }

    /** Two threads never both get past the cooldown. A hand-edited cooldown under 1 for a new trigger counts as 1. */
    private synchronized boolean claim(Rule rule, Fired fired, boolean test) {
        Instant now = clock.now();
        int cooldown = rule.cooldownSeconds();
        if (isNewTrigger(rule.trigger()) && cooldown < 1) {
            cooldown = 1;
        }
        String cooldownKey = rule.id()
                + fired.commandSender()
                        .or(() -> fired.player().map(PlayerInfo::id))
                        .map(player -> ":" + player)
                        .orElseGet(() -> playerLeft(rule, fired)
                                ? ":left:" + fired.variables().get("player")
                                : "");
        Instant last = lastRun.get(cooldownKey);
        if (!test && cooldown > 0 && last != null && now.isBefore(last.plusSeconds(cooldown))) {
            return false;
        }
        lastRun.put(cooldownKey, now);
        lastRun.put(rule.id(), now);
        return true;
    }

    private Result<String> runNow(Rule rule, Fired fired, boolean test, boolean timed) {
        if (!test) {
            for (Rule.Condition condition : rule.conditions()) {
                if (!passes(condition, fired)) {
                    return Result.success("");
                }
            }
        }
        if (!claim(rule, fired, test)) {
            return Result.success("");
        }
        // A real run: count it for the loop breaker. Test runs do not count.
        if (!test) {
            breakerCount(rule, clock.now());
        }
        Map<String, String> values = placeholders(rule, fired);
        Translator tr = texts.forServer();
        Actor actor = Actor.console(tr.t("controlcore.automation.actor", "name", rule.name()));
        int done = 0;
        List<String> failures = new ArrayList<>();
        for (Rule.Action action : rule.actions()) {
            Supplier<Result<Boolean>> perform = () -> ChangeContext.as(
                    new ChangeContext.Attribution(actor, Source.AUTOMATION, 0),
                    () -> perform(rule, action, fired, values, actor, tr));
            // Timed from here, not from the wait for the turn.
            Supplier<Result<Boolean>> once = !timed
                    ? perform
                    : () -> {
                        step = new Step(rule.name(), action.kind().id(), clock.now());
                        try {
                            return perform.get();
                        } finally {
                            step = null;
                        }
                    };
            // A mod's action takes no turn: it may wait, and nothing else must wait with it.
            Result<Boolean> result =
                    timed && action.kind() != ActionKind.MOD_ACTION ? scheduler.inTurn(once) : once.get();
            if (result.isSuccess()) {
                done++;
            } else {
                // Not the description: it can quote the value saved in the rule.
                failures.add(action.kind() + " failed (" + result.error().code() + ")");
            }
        }
        if (!failures.isEmpty()) {
            log.warn("Automation rule " + rule.name() + ": " + String.join("; ", failures));
        }
        return Result.success(Integer.toString(done) + "/" + rule.actions().size()
                + (failures.isEmpty() ? "" : " " + String.join("; ", failures)));
    }

    private Result<Boolean> perform(
            Rule rule, Rule.Action action, Fired fired, Map<String, String> values, Actor actor, Translator tr) {
        String text = fill(action.value(), values);
        Optional<PlayerId> player = fired.player().map(PlayerInfo::id);
        if (action.kind().needsPlayer() && playerLeft(rule, fired)) {
            return Result.success(false);
        }
        if (action.kind().needsPlayer() && player.isEmpty()) {
            return failure(
                    "Automation.NoPlayer",
                    Text.key(
                                    "controlcore.errors.automation.no_player",
                                    "{action} needs a player, and this trigger has none.")
                            .with(
                                    "action",
                                    tr.t("controlcore.automation.action."
                                            + action.kind().id())));
        }
        switch (action.kind()) {
            case MESSAGE_PLAYER -> notifications.message(player.get(), text);
            case MESSAGE_ALL -> notifications.broadcast(text);
            case MESSAGE_ADMINS -> notifications.toAdmins(text);
            case TITLE_PLAYER, TITLE_ALL -> {
                int bar = text.indexOf('|');
                String title = (bar < 0 ? text : text.substring(0, bar)).strip();
                String subtitle = bar < 0 ? "" : text.substring(bar + 1).strip();
                if (action.kind() == ActionKind.TITLE_ALL) {
                    notifications.titleAll(title, subtitle);
                } else {
                    notifications.title(player.get(), title, subtitle);
                }
            }
            case TOAST_PLAYER, TOAST_ALL -> {
                Leveled leveled = Leveled.of(text);
                HudText shown = HudText.toast(leveled.text());
                if (action.kind() == ActionKind.TOAST_ALL) {
                    notifications.toastAll(shown.title(), shown.body(), leveled.level(), TOAST_SECONDS);
                } else {
                    notifications.toast(player.get(), shown.title(), shown.body(), leveled.level(), TOAST_SECONDS);
                }
            }
            case WARNING_ALL -> {
                Leveled leveled = Leveled.of(text);
                HudText shown = HudText.warning(leveled.text());
                notifications.warningAll(rule.id(), shown.body(), leveled.level(), shown.minutes() * 60);
            }
            case CLEAR_WARNING -> {
                String target = action.value().strip();
                if (target.equalsIgnoreCase("all")) {
                    notifications.warningIds().forEach(notifications::clearWarningAll);
                } else {
                    notifications.clearWarningAll(target);
                }
            }
            case COMMAND_SERVER -> commands.runAsServer(command(text));
            case COMMAND_PLAYER -> commands.runAs(player.get(), command(text));
            case PROFILE -> {
                Result<String> switched = profiles.switchTo(action.value(), Optional.empty(), actor, tr);
                if (switched.isFailure()) {
                    return Result.failure(switched.error());
                }
            }
            case SET_SETTING -> {
                int equals = action.value().indexOf('=');
                Result<SettingId> id = SettingId.parse(
                        action.value().substring(0, Math.max(0, equals)).strip());
                if (id.isFailure()) {
                    return Result.failure(id.error());
                }
                Result<?> written = policy.editor(
                                ServerConfigEditor.owns(id.value()) ? serverConfig : registry, Optional.empty())
                        .write(
                                id.value(),
                                Optional.empty(),
                                fill(action.value().substring(equals + 1).strip(), values));
                if (written.isFailure()) {
                    return Result.failure(written.error());
                }
            }
            case MOD_ACTION -> {
                String[] parts = text.split("\\s+", 2);
                Optional<AutomationAction> found = actions.action(parts[0]);
                if (found.isEmpty()) {
                    return failure(
                            "Automation.UnknownAction",
                            Text.key("controlcore.errors.automation.unknown_action", "No mod offers the action {id}.")
                                    .with("id", parts[0]));
                }
                try {
                    found.get()
                            .work()
                            .accept(new ActionContext(rule.name(), player, parts.length > 1 ? parts[1] : "", values));
                } catch (Throwable e) {
                    log.error("The automation action " + parts[0] + " of a mod failed", Failures.withoutText(e));
                    Failures.throwIfFatal(e);
                    return failure(
                            "Automation.ActionFailed",
                            Text.key("controlcore.errors.automation.action_failed", "The action {id} failed.")
                                    .with("id", parts[0]));
                }
            }
            case MAINTENANCE_ON -> {
                Result<String> on = maintenance.turnOn(text, "", Optional.empty(), Optional.empty(), tr);
                if (on.isFailure()) {
                    return Result.failure(on.error());
                }
            }
            case MAINTENANCE_OFF -> {
                Result<String> off = maintenance.turnOff(Optional.empty(), tr);
                if (off.isFailure()) {
                    return Result.failure(off.error());
                }
            }
            case BACKUP -> {
                var started = backups.create(Optional.empty(), tr);
                if (started.isDone() && started.join().isFailure()) {
                    return Result.failure(started.join().error());
                }
                backups.tellAdminsIfFailed(started, "controlcore.automation.backup_failed", "name", rule.name());
            }
            case RESTART -> {
                Result<String> started =
                        RestartService.delay(text).flatMap(delay -> restart.start(delay, "", Optional.empty(), tr));
                if (started.isFailure()) {
                    return Result.failure(started.error());
                }
            }
        }
        return Result.success(true);
    }

    private boolean passes(Rule.Condition condition, Fired fired) {
        String value = condition.value();
        return switch (condition.kind()) {
            case HAS_PERMISSION ->
                fired.commandSender()
                        .or(() -> fired.player().map(PlayerInfo::id))
                        .map(player -> permissions.has(player, value))
                        .orElse(false);
            case LACKS_PERMISSION ->
                fired.commandSender()
                        .or(() -> fired.player().map(PlayerInfo::id))
                        .map(player -> !permissions.has(player, value))
                        .orElse(false);
            case IN_WORLD -> fired.world().map(value::equalsIgnoreCase).orElse(false);
            case ONLINE_BETWEEN ->
                range(value)
                        .map(range -> {
                            int online = players.online().size();
                            return online >= range[0] && online <= range[1];
                        })
                        .orElse(false);
            case TIME_BETWEEN ->
                timeRange(value)
                        .map(range -> {
                            LocalTime now = LocalTime.ofInstant(clock.now(), ZoneId.systemDefault());
                            return range[0].isAfter(range[1])
                                    ? !now.isBefore(range[0]) || now.isBefore(range[1])
                                    : !now.isBefore(range[0]) && now.isBefore(range[1]);
                        })
                        .orElse(false);
        };
    }

    private Map<String, String> placeholders(Rule rule, Fired fired) {
        Map<String, String> values = new HashMap<>(fired.variables());
        values.put("rule", rule.name());
        // A dead player who has left keeps the name read at the death.
        if (!playerLeft(rule, fired)) {
            values.put("player", fired.player().map(PlayerInfo::name).orElse(""));
        }
        values.put("world", fired.world().orElse(""));
        Map<String, String> server = serverValues.values(fired.world());
        values.putIfAbsent("tps", server.remove("tps"));
        values.putAll(server);
        return values;
    }

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{([^{}]+)}");

    /** One pass: what is put in is never read again, so a value that holds {@code {online}} stays as written. */
    static String fill(String text, Map<String, String> values) {
        Matcher found = PLACEHOLDER.matcher(text);
        StringBuilder result = new StringBuilder();
        while (found.find()) {
            String name = found.group(1);
            String value = values.containsKey(name) ? values.get(name) : found.group();
            found.appendReplacement(result, Matcher.quoteReplacement(value == null ? "" : value));
        }
        return found.appendTail(result).toString();
    }

    static double effectiveTps(ServerHealth.WorldHealth world) {
        return world.tickMillis() > 0 ? Math.min(world.targetTps(), 1000.0 / world.tickMillis()) : world.targetTps();
    }

    public AutomationView viewedBy(PlayerInfo viewer) {
        Translator tr = texts.forPlayer(Optional.of(viewer.id()));
        Optional<PlayerId> who = Optional.of(viewer.id());
        return new AutomationView() {
            @Override
            public List<Entry> list() {
                return AutomationService.this.entries(tr);
            }

            @Override
            public boolean globallyOn() {
                return settings.on();
            }

            @Override
            public Optional<Form> form(String id) {
                return find(id).map(AutomationService::form);
            }

            @Override
            public Result<String> save(Optional<String> editing, Form form, Optional<Boolean> enabled) {
                return AutomationService.this.save(editing, form, enabled, who, tr);
            }

            @Override
            public List<String> modOffers() {
                List<String> lines = new ArrayList<>();
                modActions()
                        .forEach((id, name) ->
                                lines.add(tr.t("controlcore.automation.list.action", "id", id, "name", name)));
                modTriggers()
                        .forEach((id, name) ->
                                lines.add(tr.t("controlcore.automation.list.trigger", "id", id, "name", name)));
                return lines;
            }

            @Override
            public Result<String> toggle(String id) {
                return AutomationService.this.toggle(id, who, tr);
            }

            @Override
            public Result<String> test(String id) {
                return AutomationService.this.test(id, Optional.of(viewer), who, tr);
            }

            @Override
            public Result<String> remove(String id) {
                return AutomationService.this.remove(id, who, tr);
            }

            @Override
            public String hint(String kind, String value) {
                return AutomationService.hint(kind, value, tr);
            }

            @Override
            public List<Choice> noticeTargets() {
                return recipients.targets(who, tr);
            }

            @Override
            public Result<String> send(Notice notice) {
                return recipients.send(who, notice, tr);
            }
        };
    }

    public List<AutomationView.Entry> entries(Translator tr) {
        List<AutomationView.Entry> entries = new ArrayList<>();
        for (Rule rule : store.all()) {
            Instant last = lastRun.get(rule.id());
            String next = nextRun(rule)
                    .map(time -> " · " + tr.t("controlcore.automation.next_run", "when", WHEN.format(time)))
                    .orElse("");
            entries.add(new AutomationView.Entry(
                    rule.id(),
                    rule.name(),
                    rule.enabled(),
                    summary(rule, tr) + next,
                    last == null
                            ? tr.t("controlcore.automation.never_ran")
                            : tr.t(
                                    "controlcore.automation.last_ran",
                                    "when",
                                    WHEN.format(LocalDateTime.ofInstant(last, ZoneId.systemDefault())))));
        }
        return entries;
    }

    Optional<LocalDateTime> nextRun(Rule rule) {
        if (!rule.enabled()) {
            return Optional.empty();
        }
        LocalDateTime now = LocalDateTime.ofInstant(clock.now(), ZoneId.systemDefault());
        return switch (rule.trigger()) {
            case CRON -> CronExpression.parse(rule.triggerValue()).flatMap(cron -> cron.next(now));
            case DAILY_AT ->
                clockTime(rule.triggerValue()).map(time -> {
                    LocalDateTime today = now.toLocalDate().atTime(time);
                    return today.isAfter(now) ? today : today.plusDays(1);
                });
            default -> Optional.empty();
        };
    }

    public static String summary(Rule rule, Translator tr) {
        String trigger = tr.t("controlcore.automation.trigger." + rule.trigger().id())
                + (rule.triggerValue().isEmpty() ? "" : " " + rule.triggerValue());
        List<String> conditions = new ArrayList<>();
        for (Rule.Condition condition : rule.conditions()) {
            conditions.add(
                    tr.t("controlcore.automation.condition." + condition.kind().id()) + " " + condition.value());
        }
        List<String> actionTexts = new ArrayList<>();
        for (Rule.Action action : rule.actions()) {
            actionTexts.add(
                    tr.t("controlcore.automation.action." + action.kind().id()) + ": " + action.value());
        }
        String text = tr.t("controlcore.automation.summary.when", "trigger", trigger);
        if (!conditions.isEmpty()) {
            text += " · " + tr.t("controlcore.automation.summary.if", "conditions", String.join(", ", conditions));
        }
        text += " · " + tr.t("controlcore.automation.summary.then", "actions", String.join(" + ", actionTexts));
        if (rule.cooldownSeconds() > 0) {
            text += " · " + tr.t("controlcore.automation.summary.cooldown", "seconds", rule.cooldownSeconds());
        }
        return text;
    }

    static String hint(String kind, String value, Translator tr) {
        if (value == null || value.isBlank() || value.equals("none")) {
            return "";
        }
        if (kind.equals("trigger")) {
            Optional<Trigger> trigger = Trigger.of(value);
            if (trigger.isEmpty() || trigger.get().value() == Trigger.Value.NONE) {
                return "";
            }
        }
        return tr.t("controlcore.automation.hint." + kind + "." + value);
    }

    public Optional<Rule> find(String id) {
        if (id == null) {
            return Optional.empty();
        }
        String wanted = id.strip();
        return store.all().stream()
                .filter(rule -> rule.id().equalsIgnoreCase(wanted))
                .findFirst();
    }

    public static AutomationView.Form form(Rule rule) {
        Optional<Rule.Condition> condition = rule.conditions().stream().findFirst();
        List<AutomationView.Step> steps = new ArrayList<>();
        for (Rule.Action action : rule.actions()) {
            steps.add(new AutomationView.Step(action.kind().id(), action.value()));
        }
        return new AutomationView.Form(
                rule.name(),
                rule.trigger().id(),
                rule.triggerValue(),
                condition.map(c -> c.kind().id()).orElse("none"),
                condition.map(Rule.Condition::value).orElse(""),
                steps,
                Integer.toString(rule.cooldownSeconds()));
    }

    public Result<String> save(
            Optional<String> editing, AutomationView.Form form, Optional<PlayerId> who, Translator tr) {
        return save(editing, form, Optional.empty(), who, tr);
    }

    public synchronized Result<String> save(
            Optional<String> editing,
            AutomationView.Form form,
            Optional<Boolean> enabled,
            Optional<PlayerId> who,
            Translator tr) {
        if (!mayManage(who)) {
            return forbidden();
        }
        Result<Rule> built = build(editing.flatMap(this::find), form);
        if (built.isFailure()) {
            return Result.failure(built.error());
        }
        Rule rule = enabled.map(built.value()::withEnabled).orElse(built.value());
        List<Rule> rules = new ArrayList<>(store.all());
        int index = -1;
        for (int i = 0; i < rules.size(); i++) {
            if (rules.get(i).id().equals(rule.id())) {
                index = i;
            }
        }
        if (index >= 0) {
            rules.set(index, rule);
        } else if (rules.size() >= MAX_RULES) {
            return failure(
                    "Automation.TooMany",
                    Text.key("controlcore.errors.automation.too_many", "There can be at most {max} rules.")
                            .with("max", MAX_RULES));
        } else {
            rules.add(rule);
        }
        Result<Boolean> tooMany = tooManyInputRules(editing.flatMap(this::find), rule, rules);
        if (tooMany.isFailure()) {
            return Result.failure(tooMany.error());
        }
        if (!store.saveAll(rules)) {
            return Result.failure(CommonErrors.notSaved());
        }
        timerStart.remove(rule.id());
        dailyDone.remove(rule.id());
        cronDone.remove(rule.id());
        if (rule.enabled()) {
            breakerReset(rule.id());
        }
        rebuildEventRules();
        log.info(ChangeContext.current().actor().name() + " saved the automation rule " + rule.name());
        return Result.success(tr.t("controlcore.automation.saved", "name", rule.name()));
    }

    Result<Rule> build(Optional<Rule> existing, AutomationView.Form form) {
        String name = form.name() == null ? "" : form.name().strip();
        if (name.isEmpty() || name.length() > MAX_NAME) {
            return failure(
                    "Automation.InvalidName",
                    Text.key(
                                    "controlcore.errors.automation.invalid_name",
                                    "Give the rule a name of 1 to {max} characters.")
                            .with("max", MAX_NAME));
        }
        Optional<Trigger> trigger = Trigger.of(form.trigger());
        if (trigger.isEmpty()) {
            return failure(
                    "Automation.InvalidTrigger",
                    Text.key("controlcore.errors.automation.invalid_trigger", "Pick when the rule runs."));
        }
        String triggerValue =
                form.triggerValue() == null ? "" : form.triggerValue().strip();
        if (trigger.get() == Trigger.COMMAND_RUN) {
            Optional<String> path = commandPath(triggerValue);
            if (path.isEmpty()) {
                return invalidCommandPath();
            }
            triggerValue = path.get();
            if (actions.privateCommand(triggerValue)) {
                return privateCommandError();
            }
        }
        Result<Boolean> triggerOk = checkTrigger(trigger.get(), triggerValue);
        if (triggerOk.isFailure()) {
            return Result.failure(triggerOk.error());
        }
        List<Rule.Condition> conditions = new ArrayList<>();
        Optional<ConditionKind> condition = ConditionKind.of(form.condition());
        if (condition.isPresent()) {
            String value =
                    form.conditionValue() == null ? "" : form.conditionValue().strip();
            Result<Boolean> ok = checkCondition(condition.get(), value);
            if (ok.isFailure()) {
                return Result.failure(ok.error());
            }
            conditions.add(new Rule.Condition(condition.get(), value));
        }
        List<Rule.Action> actionList = new ArrayList<>();
        for (AutomationView.Step step : form.actions()) {
            Optional<ActionKind> kind = ActionKind.of(step.kind());
            if (kind.isEmpty()) {
                continue;
            }
            String value = step.value() == null ? "" : step.value().strip();
            Result<Boolean> ok = checkAction(kind.get(), value);
            if (ok.isFailure()) {
                return Result.failure(ok.error());
            }
            Result<Boolean> unsafe = unsafePlaceholder(kind.get(), value, trigger.get());
            if (unsafe.isFailure()) {
                return Result.failure(unsafe.error());
            }
            if (kind.get().needsPlayer() && !trigger.get().playerBased() && trigger.get() != Trigger.MOD_TRIGGER) {
                Translator tr = texts.forServer();
                return failure(
                        "Automation.NeedsPlayer",
                        Text.key(
                                        "controlcore.errors.automation.needs_player",
                                        "\"{action}\" needs a player, but \"{trigger}\" has none. Use a message or title for everyone, or a player trigger.")
                                .with(
                                        "action",
                                                tr.t("controlcore.automation.action."
                                                        + kind.get().id()),
                                        "trigger",
                                                tr.t("controlcore.automation.trigger."
                                                        + trigger.get().id())));
            }
            actionList.add(new Rule.Action(kind.get(), value));
        }
        if (actionList.size() > MAX_ACTIONS) {
            return failure(
                    "Automation.TooManyActions",
                    Text.key("controlcore.errors.automation.too_many_actions", "A rule can do at most {max} things.")
                            .with("max", MAX_ACTIONS));
        }
        if (actionList.isEmpty()) {
            return failure(
                    "Automation.NoAction",
                    Text.key("controlcore.errors.automation.no_action", "Pick at least one thing the rule does."));
        }
        String cooldownText = form.cooldown() == null ? "" : form.cooldown().strip();
        Optional<Integer> cooldown = cooldownText.isEmpty()
                ? Optional.of(trigger.get().defaultCooldown())
                : number(cooldownText, 0, MAX_COOLDOWN);
        if (cooldown.isEmpty()) {
            return failure(
                    "Automation.InvalidCooldown",
                    Text.key(
                                    "controlcore.errors.automation.invalid_cooldown",
                                    "'{value}' is not a cooldown in seconds from 0 to {max}.")
                            .with("value", cooldownText, "max", MAX_COOLDOWN));
        }
        if (isNewTrigger(trigger.get()) && cooldown.get() < 1) {
            return failure(
                    "Automation.CooldownTooLow",
                    Text.key(
                                    "controlcore.errors.automation.cooldown_too_low",
                                    "The cooldown of {trigger} must be at least 1 second.")
                            .with(
                                    "trigger",
                                    texts.forServer()
                                            .t("controlcore.automation.trigger."
                                                    + trigger.get().id())));
        }
        if (trigger.get() == Trigger.PLAYER_CHATS) {
            Set<String> ruleWords = wordsOf(triggerValue);
            if (!triggerValue.isBlank() && ruleWords.isEmpty()) {
                return failure(
                        "Automation.InvalidTriggerValue",
                        Text.key(
                                        "controlcore.errors.automation.invalid_trigger_value",
                                        "'{value}' does not fit: {hint}")
                                .with("value", triggerValue)
                                .with("hint", hint("trigger", trigger.get().id(), texts.forServer())));
            }
            if (ruleWords.size() > 10) {
                return failure(
                        "Automation.InvalidTriggerValue",
                        Text.key(
                                        "controlcore.errors.automation.invalid_trigger_value",
                                        "'{value}' does not fit: {hint}")
                                .with("value", triggerValue)
                                .with("hint", hint("trigger", trigger.get().id(), texts.forServer())));
            }
        }
        String id = existing.map(Rule::id).orElseGet(() -> freeId(name));
        long order = existing.map(Rule::order).orElse(0L);
        return Result.success(new Rule(
                id,
                name,
                existing.map(Rule::enabled).orElse(true),
                trigger.get(),
                trigger.get().value() == Trigger.Value.NONE ? "" : triggerValue,
                conditions,
                actionList,
                cooldown.get(),
                order));
    }

    private Result<Boolean> checkTrigger(Trigger trigger, String value) {
        boolean ok = switch (trigger) {
            case EVERY_MINUTES -> minutes(value).isPresent();
            case DAILY_AT -> clockTime(value).isPresent();
            case CRON -> CronExpression.parse(value).isPresent();
            case TPS_BELOW -> number(value, 1, 60).isPresent();
            case ONLINE_REACHES -> number(value, 1, 100_000).isPresent();
            case MOD_TRIGGER -> value.matches("[a-z0-9][a-z0-9_-]*:[a-z0-9][a-z0-9_-]*");
            case SETTING_CHANGED -> value.isEmpty() || SettingId.parse(value).isSuccess();
            default -> true;
        };
        return ok
                ? Result.success(true)
                : failure(
                        "Automation.InvalidTriggerValue",
                        Text.key(
                                        "controlcore.errors.automation.invalid_trigger_value",
                                        "'{value}' does not fit: {hint}")
                                .with("value", value, "hint", hint("trigger", trigger.id(), texts.forServer())));
    }

    private Result<Boolean> checkCondition(ConditionKind kind, String value) {
        boolean ok = switch (kind) {
            case HAS_PERMISSION, LACKS_PERMISSION, IN_WORLD -> !value.isEmpty() && value.length() <= 128;
            case ONLINE_BETWEEN -> range(value).isPresent();
            case TIME_BETWEEN -> timeRange(value).isPresent();
        };
        return ok
                ? Result.success(true)
                : failure(
                        "Automation.InvalidConditionValue",
                        Text.key(
                                        "controlcore.errors.automation.invalid_condition_value",
                                        "'{value}' does not fit: {hint}")
                                .with("value", value, "hint", hint("condition", kind.id(), texts.forServer())));
    }

    private Result<Boolean> checkAction(ActionKind kind, String value) {
        boolean shownOnHud =
                kind == ActionKind.TOAST_PLAYER || kind == ActionKind.TOAST_ALL || kind == ActionKind.WARNING_ALL;
        if (shownOnHud && value.length() > NotificationService.MAX_TEXT) {
            return Result.failure(Recipients.invalidText());
        }
        if (shownOnHud && !value.isBlank()) {
            String text = Leveled.of(value).text();
            boolean warning = kind == ActionKind.WARNING_ALL;
            if ((warning ? HudText.warning(text) : HudText.toast(text)).body().isEmpty()) {
                int bar = value.indexOf('|');
                String prefix = !warning && bar >= 0
                        ? value.substring(0, bar + 1).strip()
                        : value.substring(0, value.indexOf(':') + 1).strip();
                return Result.failure(prefix.isEmpty() ? Recipients.invalidText() : Recipients.emptyAfter(prefix));
            }
        }
        boolean ok = switch (kind) {
            case PROFILE -> profiles.ids().contains(value);
            case SET_SETTING ->
                value.indexOf('=') > 0
                        && SettingId.parse(
                                        value.substring(0, value.indexOf('=')).strip())
                                .isSuccess();
            case MOD_ACTION -> value.matches("[a-z0-9][a-z0-9_-]*:[a-z0-9][a-z0-9_-]*(\\s.*)?");
            case CLEAR_WARNING -> value.equalsIgnoreCase("all") || value.matches("[a-z0-9][a-z0-9-]*");
            case MAINTENANCE_ON -> value.length() <= MAX_TEXT;
            case MAINTENANCE_OFF, BACKUP -> true;
            case RESTART -> RestartService.delay(value).isSuccess();
            default -> !value.isEmpty() && value.length() <= MAX_TEXT;
        };
        return ok
                ? Result.success(true)
                : failure(
                        "Automation.InvalidActionValue",
                        Text.key("controlcore.errors.automation.invalid_action_value", "'{value}' does not fit: {hint}")
                                .with("value", value, "hint", hint("action", kind.id(), texts.forServer())));
    }

    private String freeId(String name) {
        String base =
                name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty()) {
            base = "rule";
        }
        String id = base;
        for (int n = 2; find(id).isPresent(); n++) {
            id = base + "-" + n;
        }
        return id;
    }

    public synchronized Result<String> toggle(String id, Optional<PlayerId> who, Translator tr) {
        if (!mayManage(who)) {
            return forbidden();
        }
        Optional<Rule> found = find(id);
        if (found.isEmpty()) {
            return unknown(id);
        }
        Rule updated = found.get().withEnabled(!found.get().enabled());
        List<Rule> rules = new ArrayList<>();
        for (Rule rule : store.all()) {
            rules.add(rule.id().equals(updated.id()) ? updated : rule);
        }
        if (!store.saveAll(rules)) {
            return Result.failure(CommonErrors.notSaved());
        }
        timerStart.remove(updated.id());
        if (updated.enabled()) {
            breakerReset(updated.id());
        }
        rebuildEventRules();
        return Result.success(tr.t(
                updated.enabled() ? "controlcore.automation.turned_on" : "controlcore.automation.turned_off",
                "name",
                updated.name()));
    }

    public Result<String> test(String id, Optional<PlayerInfo> tester, Optional<PlayerId> who, Translator tr) {
        return test(id, tester, who, tr, Optional.empty());
    }

    Result<String> test(
            String id, Optional<PlayerInfo> tester, Optional<PlayerId> who, Translator tr, Optional<String> command) {
        if (!mayManage(who)) {
            return forbidden();
        }
        Optional<Rule> found = find(id);
        if (found.isEmpty()) {
            return unknown(id);
        }
        Rule rule = found.get();
        Map<String, String> variables = Map.of();
        if (rule.trigger() == Trigger.COMMAND_RUN) {
            Optional<String> path = commandPath(command.orElse(rule.triggerValue()));
            if (path.isEmpty()) {
                return invalidCommandPath();
            }
            if (actions.privateCommand(path.get())
                    || commandPath(rule.triggerValue())
                            .filter(actions::privateCommand)
                            .isPresent()) {
                return privateCommandError();
            }
            variables = Map.of("command", path.get());
        }
        Result<String> result =
                run(rule, new Fired(tester, tester.flatMap(player -> sessions.world(player.id())), variables), true);
        String[] parts = result.value().split(" ", 2);
        return Result.success(tr.t("controlcore.automation.tested", "name", rule.name(), "done", parts[0])
                + (parts.length > 1 ? " " + parts[1] : ""));
    }

    public synchronized Result<String> remove(String id, Optional<PlayerId> who, Translator tr) {
        if (!mayManage(who)) {
            return forbidden();
        }
        Optional<Rule> found = find(id);
        if (found.isEmpty()) {
            return unknown(id);
        }
        List<Rule> rules = new ArrayList<>(store.all());
        rules.removeIf(rule -> rule.id().equals(found.get().id()));
        if (!store.saveAll(rules)) {
            return Result.failure(CommonErrors.notSaved());
        }
        breakerReset(found.get().id());
        rebuildEventRules();
        log.info("Automation rule removed: " + found.get().name());
        return Result.success(
                tr.t("controlcore.automation.removed", "name", found.get().name()));
    }

    public Map<String, String> modActions() {
        Map<String, String> found = new LinkedHashMap<>();
        actions.actions().forEach(action -> found.put(action.id(), action.displayName()));
        return found;
    }

    public Map<String, String> modTriggers() {
        return actions.triggers();
    }

    private static String command(String text) {
        String stripped = text.strip();
        return stripped.startsWith("/") ? stripped.substring(1) : stripped;
    }

    static Optional<Integer> minutes(String text) {
        return number(text, 1, 1440);
    }

    static Optional<Integer> number(String text, int min, int max) {
        String value = text == null ? "" : text.strip();
        if (!value.matches("\\d{1,7}")) {
            return Optional.empty();
        }
        int number = Integer.parseInt(value);
        return number >= min && number <= max ? Optional.of(number) : Optional.empty();
    }

    public static Optional<LocalTime> clockTime(String text) {
        try {
            return Optional.of(LocalTime.parse(text == null ? "" : text.strip(), CLOCK));
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }

    static Optional<int[]> range(String text) {
        String[] parts = (text == null ? "" : text).split("-");
        if (parts.length != 2) {
            return Optional.empty();
        }
        Optional<Integer> low = number(parts[0], 0, 100_000);
        Optional<Integer> high = number(parts[1], 0, 100_000);
        return low.isPresent() && high.isPresent() && low.get() <= high.get()
                ? Optional.of(new int[] {low.get(), high.get()})
                : Optional.empty();
    }

    static Optional<LocalTime[]> timeRange(String text) {
        String[] parts = (text == null ? "" : text).split("-");
        if (parts.length != 2) {
            return Optional.empty();
        }
        Optional<LocalTime> from = clockTime(parts[0]);
        Optional<LocalTime> to = clockTime(parts[1]);
        return from.isPresent() && to.isPresent() && !from.get().equals(to.get())
                ? Optional.of(new LocalTime[] {from.get(), to.get()})
                : Optional.empty();
    }

    /** {message} and {word} hold text a player typed; they may not be re-filled into an action that runs for others. */
    private static final Pattern UNSAFE_PLACEHOLDER = Pattern.compile("\\{(message|word)}");

    private Result<Boolean> unsafePlaceholder(ActionKind kind, String value, Trigger trigger) {
        if (trigger == Trigger.MOD_TRIGGER) {
            // Mods pass their own variables there; existing mod-trigger rules may use them. Decided later.
            return Result.success(true);
        }
        boolean bad = switch (kind) {
            case COMMAND_SERVER, COMMAND_PLAYER, SET_SETTING, MOD_ACTION ->
                UNSAFE_PLACEHOLDER.matcher(value).find();
            default -> false;
        };
        return bad
                ? Result.failure(Error.validation(
                        "Automation.UnsafePlaceholder",
                        Text.key(
                                        "controlcore.errors.automation.unsafe_placeholder",
                                        "{placeholder} is text a player typed and could become part of a command or "
                                                + "setting; it may not be used in a {action} action.")
                                .with(
                                        "placeholder",
                                        placeholderOf(value),
                                        "action",
                                        texts.forServer().t("controlcore.automation.action." + kind.id()))))
                : Result.success(true);
    }

    private static String placeholderOf(String value) {
        var found = UNSAFE_PLACEHOLDER.matcher(value);
        return found.find() ? found.group() : "";
    }

    /** Refuses a new chat or command rule when there are already 20 of that trigger. */
    private Result<Boolean> tooManyInputRules(Optional<Rule> existing, Rule rule, List<Rule> allRules) {
        Trigger trigger = rule.trigger();
        if ((trigger != Trigger.PLAYER_CHATS && trigger != Trigger.COMMAND_RUN)
                || existing.map(Rule::trigger).orElse(null) == trigger) {
            return Result.success(true);
        }
        long others = allRules.stream()
                .filter(r -> r.trigger() == trigger && !r.id().equals(rule.id()))
                .count();
        if (others >= MAX_RULES_PER_INPUT_TRIGGER) {
            return failure(
                    "Automation.TooManyForTrigger",
                    Text.key(
                                    "controlcore.errors.automation.too_many_for_trigger",
                                    "There can be at most {max} {trigger} rules.")
                            .with("max", MAX_RULES_PER_INPUT_TRIGGER)
                            .with(
                                    "trigger",
                                    texts.forServer()
                                            .t("controlcore.automation.trigger."
                                                    + rule.trigger().id())));
        }
        return Result.success(true);
    }

    /** The triggers whose rules live in the second rules file ({@code AutomationEventRules.json}). */
    public static boolean isNewTrigger(Trigger trigger) {
        return trigger == Trigger.PLAYER_DIES || trigger == Trigger.PLAYER_CHATS || trigger == Trigger.COMMAND_RUN;
    }

    private Optional<String> commandPath(String value) {
        try {
            return commandPaths.namedPath(value);
        } catch (RuntimeException | LinkageError ignored) {
            return Optional.empty();
        }
    }

    private static <T> Result<T> privateCommandError() {
        return failure(
                "Automation.PrivateCommand",
                Text.key(
                        "controlcore.errors.automation.private_command",
                        "Private commands cannot trigger automation."));
    }

    private static <T> Result<T> invalidCommandPath() {
        return failure(
                "Automation.InvalidTriggerValue",
                Text.key(
                        "controlcore.errors.automation.command_path", "Enter a known command path without arguments."));
    }

    private static <T> Result<T> failure(String code, Text message) {
        return Result.failure(Error.validation(code, message));
    }

    private <T> Result<T> unknown(String id) {
        return Result.failure(Error.notFound(
                "Automation.Unknown",
                Text.key("controlcore.errors.automation.unknown", "There is no rule {id}.")
                        .with("id", id == null ? "" : id)));
    }

    private static <T> Result<T> forbidden() {
        return Result.failure(Error.forbidden(
                "Automation.Forbidden",
                Text.key("controlcore.errors.automation.forbidden", "Only admins can manage automation rules.")));
    }
}
