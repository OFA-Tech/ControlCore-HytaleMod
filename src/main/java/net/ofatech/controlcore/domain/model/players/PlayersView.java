package net.ofatech.controlcore.domain.model.players;

import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.ports.game.PlayerAdmin;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public interface PlayersView {

    enum Filter {
        ALL,
        ONLINE,
        OFFLINE,
        BANNED,
        WHITELISTED,
        OPERATORS,
        MUTED,
        FROZEN;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Filter of(String id) {
            for (Filter filter : values()) {
                if (filter.id().equals(id)) {
                    return filter;
                }
            }
            return ALL;
        }
    }

    record Entry(
            String id,
            String name,
            boolean online,
            boolean banned,
            boolean whitelisted,
            boolean operator,
            boolean muted,
            boolean frozen,
            String status,
            String ban) {

        public String initial() {
            String shown = name.isEmpty() ? id : name;
            return shown.isEmpty() ? "?" : shown.substring(0, 1).toUpperCase(Locale.ROOT);
        }

        public int colour(int colours) {
            return Math.floorMod(id.hashCode(), colours);
        }

        public boolean matches(Filter filter, String query) {
            boolean kept = switch (filter) {
                case ALL -> true;
                case ONLINE -> online;
                case OFFLINE -> !online;
                case BANNED -> banned;
                case WHITELISTED -> whitelisted;
                case OPERATORS -> operator;
                case MUTED -> muted;
                case FROZEN -> frozen;
            };
            String wanted = query == null ? "" : query.strip().toLowerCase(Locale.ROOT);
            return kept && (wanted.isEmpty() || name.toLowerCase(Locale.ROOT).contains(wanted) || id.contains(wanted));
        }
    }

    record Choice(String id, String label) {}

    record Rights(
            boolean kick,
            boolean gameMode,
            boolean teleport,
            boolean ban,
            boolean whitelist,
            boolean groups,
            boolean mute,
            boolean freeze,
            boolean inventory,
            boolean inspect,
            boolean notes,
            boolean forget,
            boolean warn,
            boolean reports) {
        public Rights(
                boolean kick,
                boolean gameMode,
                boolean teleport,
                boolean ban,
                boolean whitelist,
                boolean groups,
                boolean mute,
                boolean freeze,
                boolean inventory,
                boolean inspect,
                boolean notes,
                boolean forget) {
            this(
                    kick, gameMode, teleport, ban, whitelist, groups, mute, freeze, inventory, inspect, notes, forget,
                    false, false);
        }
    }

    record Line(String text, boolean heading) {}

    record Details(String title, List<Line> lines) {

        public Details {
            lines = List.copyOf(lines);
        }
    }

    record Inventory(boolean readable, List<PlayerAdmin.Item> items) {

        public Inventory {
            items = List.copyOf(items);
        }
    }

    record ChatLine(Instant at, PlayerId player, String name, String text) {}

    record Fact(String label, String value) {}

    record Profile(
            Entry entry,
            List<Fact> facts,
            DeathRule rule,
            String outcome,
            boolean mayChangeRule,
            boolean maySeeInventory,
            List<String> notes,
            List<ChatLine> chat) {

        public Profile {
            facts = List.copyOf(facts);
            notes = List.copyOf(notes);
            chat = List.copyOf(chat);
        }
    }

    String viewer();

    Rights rights();

    List<Entry> list();

    List<Choice> filters();

    List<Choice> lengths();

    boolean showHeads();

    /** The player's picture, sent to the viewer; empty when the initial is to be shown. */
    CompletionStage<Optional<Avatar>> picture(String id, AvatarRequest.Shot shot);

    CompletableFuture<Optional<String>> resolve(String id);

    CompletableFuture<Optional<String>> live(String id);

    CompletableFuture<Result<String>> ban(String player, String length, String reason);

    Result<String> unban(String id);

    Result<String> kick(String id, String reason);

    CompletableFuture<Result<String>> toggleGameMode(String id);

    CompletableFuture<Result<String>> teleportTo(String id);

    CompletableFuture<Result<String>> bring(String id);

    List<Choice> groups();

    List<String> groupPermissions(String group);

    CompletableFuture<Result<String>> whitelist(String player, boolean add);

    CompletableFuture<Result<String>> operator(String player, boolean add);

    CompletableFuture<Result<String>> group(String player, String group, boolean add);

    CompletableFuture<Result<String>> onlyGroup(String player, String group);

    boolean whitelistRequired();

    Result<String> requireWhitelist(boolean on);

    Result<String> groupPermission(String group, String node, boolean add);

    CompletableFuture<Result<String>> mute(String player, String length, boolean add);

    CompletableFuture<Result<String>> freeze(String player, boolean add);

    CompletableFuture<Result<DeathRule>> deathRule(String player);

    CompletableFuture<Result<String>> setDeathRule(String player, DeathRule rule);

    /** With the custom choice, a percentage that is left out stays as saved. */
    CompletableFuture<Result<String>> setDeathRule(
            String player, String choice, Optional<String> items, Optional<String> wear);

    CompletableFuture<Result<String>> apply(PlayerAction action, PlayerAction.Input input);

    CompletableFuture<Result<Details>> details(String id);

    CompletableFuture<Result<Profile>> profile(String id);

    /** Speed and jump of an online player, one line each, for an admin: the admin's percent, the factors, the result. */
    Result<List<String>> movement(String id);

    /** A staff note about a player (the player is not told). Needs the notes right. */
    CompletableFuture<Result<String>> note(String player, String text);

    default CompletableFuture<Result<String>> warn(String player, String reason) {
        return CompletableFuture.completedFuture(Result.failure(net.ofatech.controlcore.domain.result.Error.failure(
                "Moderation.Unavailable", "Warnings are not available.")));
    }

    /** The notes about a player, one line each, for who has the notes right. */
    CompletableFuture<Result<List<String>>> notes(String player);

    /** Deletes what moderation keeps about the player. Admins only. */
    CompletableFuture<Result<String>> forget(String player);

    /** File a report about a player. The reporter is the player who acts; the reported player is not told. */
    default CompletableFuture<Result<String>> report(String player, String reason, String text) {
        return CompletableFuture.completedFuture(
                Result.failure(Error.failure("Moderation.Unavailable", "Reports are not available.")));
    }

    /** The staff reports inbox, open ones first. Needs the Reports right. */
    default CompletableFuture<Result<String>> reports() {
        return CompletableFuture.completedFuture(
                Result.failure(Error.failure("Moderation.Unavailable", "Reports are not available.")));
    }

    Details chat();

    CompletableFuture<Result<Inventory>> inventory(String id);

    CompletableFuture<Result<String>> openInventory(String id);

    List<ChatLine> recentChat();

    Subscription onChange(Runnable listener);
}
