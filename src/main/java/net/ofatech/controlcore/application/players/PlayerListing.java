package net.ofatech.controlcore.application.players;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.application.automation.SessionService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.text.PlainText;
import net.ofatech.controlcore.application.worlds.WorldsService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.players.PlayersView.Details;
import net.ofatech.controlcore.domain.model.players.PlayersView.Entry;
import net.ofatech.controlcore.domain.model.players.PlayersView.Line;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.game.AccessLists;
import net.ofatech.controlcore.domain.ports.game.Bans.Ban;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.result.Result;

public final class PlayerListing {

    private final Players players;
    private final PlayerData data;
    private final PlayerDirectory directory;
    private final PlayerModeration moderation;
    private final PlayerAdmin admin;
    private final AccessLists access;
    private final SessionService sessions;
    private final BansService bans;
    private final RecentChat chat;
    private final Clock clock;
    private final WorldsService worlds;

    public PlayerListing(
            Players players,
            PlayerData data,
            PlayerDirectory directory,
            PlayerModeration moderation,
            PlayerAdmin admin,
            AccessLists access,
            SessionService sessions,
            BansService bans,
            RecentChat chat,
            Clock clock,
            WorldsService worlds) {
        this.worlds = worlds;
        this.players = players;
        this.data = data;
        this.directory = directory;
        this.moderation = moderation;
        this.admin = admin;
        this.access = access;
        this.sessions = sessions;
        this.bans = bans;
        this.chat = chat;
        this.clock = clock;
    }

    List<Entry> list(Optional<PlayerId> viewer, Translator tr) {
        Map<PlayerId, String> names = new LinkedHashMap<>();
        Set<PlayerId> online = new HashSet<>();
        for (PlayerInfo player : players.online()) {
            names.put(player.id(), player.name());
            online.add(player.id());
        }
        data.all().forEach((id, values) -> {
            if (values.containsKey(SessionService.FIRST_JOIN)
                    || values.containsKey(PlayerModeration.MUTED_UNTIL)
                    || values.containsKey(PlayerModeration.FROZEN)
                    || values.containsKey(PlayerDeathRules.RULE)) {
                String name = values.get(SessionService.NAME);
                names.putIfAbsent(id, name == null ? bans.knownName(id).orElse("") : name);
            }
        });
        Set<PlayerId> whitelisted = access.whitelisted();
        whitelisted.forEach(id -> names.putIfAbsent(id, bans.knownName(id).orElse("")));
        Map<PlayerId, Ban> banned = new HashMap<>();
        for (Ban ban : bans.all()) {
            banned.putIfAbsent(ban.target(), ban);
            names.putIfAbsent(ban.target(), bans.knownName(ban.target()).orElse(""));
        }
        Instant now = clock.now();
        List<Entry> entries = new ArrayList<>();
        names.forEach((id, name) -> {
            boolean shown = online.contains(id) && !players.concealed(viewer, id);
            entries.add(entry(viewer, id, name, shown, Optional.ofNullable(banned.get(id)), whitelisted, now, tr));
        });
        entries.sort(Comparator.comparing((Entry entry) -> !entry.online())
                .thenComparing(entry -> entry.name().isEmpty())
                .thenComparing(entry -> entry.name().toLowerCase(Locale.ROOT)));
        return entries;
    }

    private Entry entry(
            Optional<PlayerId> viewer,
            PlayerId id,
            String name,
            boolean online,
            Optional<Ban> ban,
            Set<PlayerId> whitelisted,
            Instant now,
            Translator tr) {
        Set<String> groups = access.groupsOf(id);
        return new Entry(
                id.value().toString(),
                name == null ? "" : name,
                online,
                ban.filter(found -> found.inEffect(now)).isPresent(),
                whitelisted.contains(id),
                groups.contains(access.operatorGroup()),
                moderation.activeMute(id).isPresent(),
                moderation.frozen(id),
                status(viewer, id, online, tr) + groupsText(groups, tr),
                ban.map(found -> banText(found, now, tr)).orElse(""));
    }

    CompletableFuture<PlayersView.Profile> profile(
            Optional<PlayerId> viewer,
            PlayerId id,
            PlayerDeathRules deathRules,
            boolean mayChangeRule,
            boolean maySeeInventory,
            Translator tr) {
        boolean online = directory.online(viewer, id);
        Optional<Ban> ban = bans.find(id);
        Entry entry = entry(viewer, id, directory.nameOf(id), online, ban, access.whitelisted(), clock.now(), tr);
        List<String> notes = new ArrayList<>();
        ban.ifPresent(found -> notes.add(bans.details(found, tr)));
        moderation.activeMute(id).ifPresent(until -> notes.add(moderation.shownMute(until, tr)));
        if (moderation.frozen(id)) {
            notes.add(tr.t("controlcore.players.details.frozen"));
        }
        movement(viewer, id, tr).ifPresent(notes::addAll);
        Optional<String> world = online ? sessions.world(id) : Optional.empty();
        CompletableFuture<Optional<String>> mode =
                online ? admin.gameMode(id) : CompletableFuture.completedFuture(Optional.empty());
        return mode.thenApply(foundMode -> new PlayersView.Profile(
                entry,
                facts(viewer, id, online, world, foundMode, tr),
                deathRules.of(id),
                deathRules.now(id, world, tr),
                mayChangeRule,
                maySeeInventory,
                notes,
                chatLines(chatOf(viewer, id))));
    }

    /** Speed and jump of an online player, one line each, for an admin; empty when the player is not online. */
    Optional<List<String>> movement(Optional<PlayerId> viewer, PlayerId id, Translator tr) {
        return players.concealed(viewer, id) ? Optional.empty() : worlds.movementLines(id, tr);
    }

    private List<PlayersView.Fact> facts(
            Optional<PlayerId> viewer,
            PlayerId id,
            boolean online,
            Optional<String> world,
            Optional<String> mode,
            Translator tr) {
        List<PlayersView.Fact> facts = new ArrayList<>();
        if (online) {
            facts.add(fact("world", world.orElse("-"), tr));
            facts.add(fact(
                    "mode", mode.map(found -> PlayerControl.modeName(found, tr)).orElse("-"), tr));
            OptionalInt ping = admin.ping(id);
            facts.add(
                    fact("ping", ping.isPresent() ? tr.t("controlcore.players.ping", "ms", ping.getAsInt()) : "-", tr));
        } else {
            facts.add(fact(
                    "last_seen",
                    sessions.lastSeen(viewer, id).map(PlainText::when).orElse("-"),
                    tr));
        }
        facts.add(fact("played", playtime(viewer, id), tr));
        facts.add(fact("first_join", when(id, SessionService.FIRST_JOIN), tr));
        Set<String> groups = access.groupsOf(id);
        facts.add(fact("groups", groups.isEmpty() ? "-" : labels(groups), tr));
        return facts;
    }

    private static PlayersView.Fact fact(String key, String value, Translator tr) {
        return new PlayersView.Fact(tr.t("controlcore.players.fact." + key), value);
    }

    private String when(PlayerId id, String key) {
        return instant(id, key).map(PlainText::when).orElse("-");
    }

    private String banText(Ban ban, Instant now, Translator tr) {
        return tr.t(
                ban.inEffect(now) ? "controlcore.players.ban.active" : "controlcore.players.ban.expired",
                "details",
                bans.details(ban, tr));
    }

    private String status(Optional<PlayerId> viewer, PlayerId id, boolean online, Translator tr) {
        String played = playtime(viewer, id);
        if (online) {
            return tr.t(
                    "controlcore.players.status.online",
                    "world",
                    sessions.world(id).orElse("-"),
                    "played",
                    played);
        }
        Optional<Instant> first = instant(id, SessionService.FIRST_JOIN);
        if (first.isEmpty()) {
            return tr.t("controlcore.players.status.unknown");
        }
        return tr.t(
                "controlcore.players.status.offline",
                "when",
                sessions.lastSeen(viewer, id)
                        .or(() -> first)
                        .map(PlainText::when)
                        .orElse("-"),
                "played",
                played);
    }

    CompletableFuture<Optional<String>> live(Optional<PlayerId> viewer, PlayerId id, Translator tr) {
        if (!directory.online(viewer, id)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        OptionalInt ping = admin.ping(id);
        return admin.gameMode(id)
                .thenApply(mode -> Optional.of(tr.t(
                                "controlcore.players.status.live",
                                "world",
                                sessions.world(id).orElse("-"),
                                "mode",
                                mode.map(found -> PlayerControl.modeName(found, tr))
                                        .orElse("?"),
                                "ping",
                                ping.isPresent()
                                        ? tr.t("controlcore.players.ping", "ms", ping.getAsInt())
                                        : tr.t("controlcore.players.ping_unknown"),
                                "played",
                                playtime(viewer, id))
                        + groupsText(access.groupsOf(id), tr)));
    }

    private String groupsText(Set<String> groups, Translator tr) {
        return groups.isEmpty() ? "" : " · " + tr.t("controlcore.players.groups", "groups", labels(groups));
    }

    private String labels(Set<String> groups) {
        return String.join(", ", groups.stream().map(access::label).toList());
    }

    CompletableFuture<Result<Details>> details(
            Optional<PlayerId> viewer, PlayerId id, boolean inventory, Translator tr) {
        List<Line> lines = new ArrayList<>();
        boolean online = directory.online(viewer, id);
        String name = directory.nameOf(id);
        lines.add(new Line(tr.t("controlcore.players.details.about"), true));
        lines.add(new Line(
                tr.t("controlcore.players.details.uuid", "uuid", id.value().toString()), false));
        lines.add(new Line(status(viewer, id, online, tr), false));
        Set<String> groups = access.groupsOf(id);
        lines.add(new Line(
                tr.t("controlcore.players.details.groups", "groups", groups.isEmpty() ? "-" : labels(groups)), false));
        lines.add(new Line(
                tr.t(
                        "controlcore.players.details.whitelist",
                        "value",
                        tr.t(
                                access.whitelisted().contains(id)
                                        ? "controlcore.players.value.yes"
                                        : "controlcore.players.value.no")),
                false));
        instant(id, SessionService.FIRST_JOIN)
                .ifPresent(first -> lines.add(new Line(
                        tr.t("controlcore.players.details.first_join", "when", PlainText.when(first)), false)));
        bans.find(id).ifPresent(ban -> lines.add(new Line(bans.details(ban, tr), false)));
        moderation.activeMute(id).ifPresent(until -> lines.add(new Line(moderation.shownMute(until, tr), false)));
        if (moderation.frozen(id)) {
            lines.add(new Line(tr.t("controlcore.players.details.frozen"), false));
        }
        lines.add(new Line(tr.t("controlcore.players.details.chat"), true));
        List<RecentChat.Line> theirs = chatOf(viewer, id);
        if (theirs.isEmpty()) {
            lines.add(new Line(tr.t("controlcore.players.details.no_chat"), false));
        }
        theirs.forEach(line -> lines.add(new Line(PlainText.clock(line.at()) + "  " + line.text(), false)));
        if (!inventory) {
            return CompletableFuture.completedFuture(Result.success(new Details(name, lines)));
        }
        lines.add(new Line(tr.t("controlcore.players.details.inventory"), true));
        if (!online) {
            lines.add(new Line(tr.t("controlcore.players.details.inventory_offline"), false));
            return CompletableFuture.completedFuture(Result.success(new Details(name, lines)));
        }
        return admin.inventory(id).thenApply(items -> {
            List<Line> all = new ArrayList<>(lines);
            if (items.isEmpty()) {
                all.add(new Line(tr.t("controlcore.players.details.inventory_offline"), false));
            } else if (items.get().isEmpty()) {
                all.add(new Line(tr.t("controlcore.players.details.inventory_empty"), false));
            } else {
                Map<String, Integer> counts = new TreeMap<>();
                items.get().forEach(item -> counts.merge(item.id(), item.quantity(), Integer::sum));
                counts.forEach((item, count) -> all.add(
                        new Line(tr.t("controlcore.players.details.item", "item", item, "count", count), false)));
            }
            return Result.success(new Details(name, all));
        });
    }

    CompletableFuture<Result<PlayersView.Inventory>> inventory(Optional<PlayerId> viewer, PlayerId id) {
        PlayersView.Inventory offline = new PlayersView.Inventory(false, List.of());
        if (!directory.online(viewer, id)) {
            return CompletableFuture.completedFuture(Result.success(offline));
        }
        return admin.inventory(id)
                .thenApply(items -> Result.success(
                        items.map(list -> new PlayersView.Inventory(true, list)).orElse(offline)));
    }

    String nameOf(PlayerId id) {
        return directory.nameOf(id);
    }

    boolean online(Optional<PlayerId> viewer, PlayerId id) {
        return directory.online(viewer, id);
    }

    List<PlayersView.ChatLine> recentChat(Optional<PlayerId> viewer) {
        return chatLines(seenChat(viewer));
    }

    private List<RecentChat.Line> seenChat(Optional<PlayerId> viewer) {
        return chat.last(RecentChat.SHOWN).stream()
                .filter(line -> !players.concealed(viewer, line.player()))
                .toList();
    }

    private List<RecentChat.Line> chatOf(Optional<PlayerId> viewer, PlayerId id) {
        return players.concealed(viewer, id) ? List.of() : chat.of(id, RecentChat.PER_PLAYER);
    }

    private static List<PlayersView.ChatLine> chatLines(List<RecentChat.Line> lines) {
        return lines.stream()
                .map(line -> new PlayersView.ChatLine(line.at(), line.player(), line.name(), line.text()))
                .toList();
    }

    Details chatView(Optional<PlayerId> viewer, Translator tr) {
        List<RecentChat.Line> recent = seenChat(viewer);
        List<Line> lines = new ArrayList<>();
        if (recent.isEmpty()) {
            lines.add(new Line(tr.t("controlcore.players.chat.empty"), false));
        }
        recent.forEach(line ->
                lines.add(new Line(PlainText.clock(line.at()) + "  " + line.name() + ": " + line.text(), false)));
        return new Details(tr.t("controlcore.players.chat.title"), lines);
    }

    private String playtime(Optional<PlayerId> viewer, PlayerId id) {
        Duration played =
                sessions.find(viewer, id).map(session -> session.playtime()).orElse(Duration.ZERO);
        long minutes = played.toMinutes();
        return minutes >= 60 ? (minutes / 60) + "h " + (minutes % 60) + "m" : minutes + "m";
    }

    private Optional<Instant> instant(PlayerId id, String key) {
        try {
            return data.get(id, key).map(Instant::parse);
        } catch (DateTimeParseException e) {
            return Optional.empty();
        }
    }
}
