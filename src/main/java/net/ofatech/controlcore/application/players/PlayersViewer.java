package net.ofatech.controlcore.application.players;

import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.function.Function;
import net.ofatech.controlcore.application.avatar.AvatarService;
import net.ofatech.controlcore.application.bans.BansService;
import net.ofatech.controlcore.application.text.ReportTexts;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.avatar.Avatar;
import net.ofatech.controlcore.domain.model.avatar.AvatarRequest;
import net.ofatech.controlcore.domain.model.moderation.PlayerReport;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.PlayerAction;
import net.ofatech.controlcore.domain.model.players.PlayersView;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

final class PlayersViewer implements PlayersView {

    private final Optional<PlayerId> who;
    private final Translator tr;
    private final PlayerRights guard;
    private final PlayerListing listing;
    private final PlayerModeration moderation;
    private final PlayerAccess access;
    private final PlayerControl control;
    private final PlayerDeathRules deathRules;
    private final BansService bans;
    private final ModerationService notes;
    private final PlayersChanges changes;
    private final AvatarService avatars;

    PlayersViewer(
            Optional<PlayerId> who,
            Translator tr,
            PlayerRights guard,
            PlayerListing listing,
            PlayerModeration moderation,
            PlayerAccess access,
            PlayerControl control,
            PlayerDeathRules deathRules,
            BansService bans,
            ModerationService notes,
            PlayersChanges changes,
            AvatarService avatars) {
        this.avatars = avatars;
        this.notes = notes;
        this.who = who;
        this.tr = tr;
        this.guard = guard;
        this.listing = listing;
        this.moderation = moderation;
        this.access = access;
        this.control = control;
        this.deathRules = deathRules;
        this.bans = bans;
        this.changes = changes;
    }

    @Override
    public String viewer() {
        return who.map(id -> id.value().toString()).orElse("");
    }

    @Override
    public Rights rights() {
        return guard.rights(who);
    }

    @Override
    public List<Entry> list() {
        return guard.maySee(who) ? listing.list(who, tr) : List.of();
    }

    @Override
    public List<Choice> filters() {
        return Arrays.stream(Filter.values())
                .map(filter -> new Choice(filter.id(), tr.t("controlcore.players.filter." + filter.id())))
                .toList();
    }

    @Override
    public List<Choice> lengths() {
        return bans.lengths(tr);
    }

    @Override
    public boolean showHeads() {
        return bans.showHeads();
    }

    @Override
    public CompletionStage<Optional<Avatar>> picture(String id, AvatarRequest.Shot shot) {
        Optional<PlayerId> of = PlayerDirectory.parse(id);
        return who.isPresent() && of.isPresent() && guard.maySee(who)
                ? avatars.forScreen(who.get(), of.get(), shot)
                : CompletableFuture.completedFuture(Optional.empty());
    }

    @Override
    public CompletableFuture<Optional<String>> resolve(String id) {
        return PlayerDirectory.parse(id).map(bans::resolve).orElse(CompletableFuture.completedFuture(Optional.empty()));
    }

    @Override
    public CompletableFuture<Optional<String>> live(String id) {
        if (!guard.maySee(who)) {
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return PlayerDirectory.parse(id)
                .map(found -> listing.live(who, found, tr))
                .orElse(CompletableFuture.completedFuture(Optional.empty()));
    }

    @Override
    public CompletableFuture<Result<String>> ban(String player, String length, String reason) {
        return bans.ban(who, player, length, reason, tr);
    }

    @Override
    public Result<String> unban(String id) {
        return bans.unban(who, id, tr);
    }

    @Override
    public Result<String> kick(String id, String reason) {
        return PlayerDirectory.parse(id)
                .map(found -> moderation.kick(who, found, reason, tr))
                .orElse(Result.failure(PlayerErrors.failed()));
    }

    @Override
    public CompletableFuture<Result<String>> toggleGameMode(String id) {
        return byId(id, found -> control.toggleGameMode(who, found, tr));
    }

    @Override
    public CompletableFuture<Result<String>> teleportTo(String id) {
        return who.map(me -> byId(id, found -> control.teleport(who, me, found, false, tr)))
                .orElseGet(() -> PlayerDirectory.completed(Result.failure(PlayerErrors.playersOnly())));
    }

    @Override
    public CompletableFuture<Result<String>> bring(String id) {
        return who.map(me -> byId(id, found -> control.teleport(who, found, me, true, tr)))
                .orElseGet(() -> PlayerDirectory.completed(Result.failure(PlayerErrors.playersOnly())));
    }

    @Override
    public List<Choice> groups() {
        return access.groups(who);
    }

    @Override
    public List<String> groupPermissions(String group) {
        return access.groupPermissions(who, group);
    }

    @Override
    public CompletableFuture<Result<String>> whitelist(String player, boolean add) {
        return access.setWhitelisted(who, player, add, tr);
    }

    @Override
    public CompletableFuture<Result<String>> operator(String player, boolean add) {
        return access.setGroup(who, player, access.operatorGroup(), add, tr);
    }

    @Override
    public CompletableFuture<Result<String>> group(String player, String group, boolean add) {
        return access.setGroup(who, player, group, add, tr);
    }

    @Override
    public CompletableFuture<Result<String>> onlyGroup(String player, String group) {
        return access.setOnlyGroup(who, player, group, tr);
    }

    @Override
    public boolean whitelistRequired() {
        return access.whitelistRequired();
    }

    @Override
    public Result<String> requireWhitelist(boolean on) {
        return access.requireWhitelist(who, on, tr);
    }

    @Override
    public Result<String> groupPermission(String group, String node, boolean add) {
        return access.setGroupPermission(who, group, node, add, tr);
    }

    @Override
    public CompletableFuture<Result<String>> mute(String player, String length, boolean add) {
        return moderation.setMuted(who, player, length, add, tr);
    }

    @Override
    public CompletableFuture<Result<String>> freeze(String player, boolean add) {
        return moderation.setFrozen(who, player, add, tr);
    }

    @Override
    public CompletableFuture<Result<DeathRule>> deathRule(String player) {
        return deathRules.read(who, player);
    }

    @Override
    public CompletableFuture<Result<String>> setDeathRule(String player, DeathRule rule) {
        return deathRules.set(who, player, rule, tr);
    }

    @Override
    public CompletableFuture<Result<String>> setDeathRule(
            String player, String choice, Optional<String> items, Optional<String> wear) {
        return deathRules.set(who, player, choice, items, wear, tr);
    }

    @Override
    public CompletableFuture<Result<String>> apply(PlayerAction action, PlayerAction.Input input) {
        if (action.needs(PlayerAction.Field.PLAYER)
                && PlayerDirectory.clean(input.player()).isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.noPlayer()));
        }
        return switch (action) {
            case BAN -> ban(input.player(), input.length(), input.reason());
            case UNBAN -> PlayerDirectory.completed(unban(input.player()));
            case KICK -> PlayerDirectory.completed(moderation.kickNamed(who, input.player(), input.reason(), tr));
            case WHITELIST_ADD, WHITELIST_REMOVE -> whitelist(input.player(), action == PlayerAction.WHITELIST_ADD);
            case MUTE_ADD, MUTE_REMOVE -> mute(input.player(), input.length(), action == PlayerAction.MUTE_ADD);
            case FREEZE_ADD, FREEZE_REMOVE -> freeze(input.player(), action == PlayerAction.FREEZE_ADD);
            case OP_ADD, OP_REMOVE -> operator(input.player(), action == PlayerAction.OP_ADD);
            case GROUP_ADD, GROUP_REMOVE -> group(input.player(), input.group(), action == PlayerAction.GROUP_ADD);
            case GROUP_SET -> onlyGroup(input.player(), input.group());
            case NODE_ADD, NODE_REMOVE ->
                PlayerDirectory.completed(
                        groupPermission(input.group(), input.node(), action == PlayerAction.NODE_ADD));
            case NOTE_ADD -> note(input.player(), input.reason());
            case WARN -> warn(input.player(), input.reason());
            case FORGET -> forget(input.player());
        };
    }

    @Override
    public CompletableFuture<Result<String>> note(String player, String text) {
        if (!guard.mayNote(who)) {
            return PlayerDirectory.completed(Result.failure(moderationForbidden()));
        }
        return notes.noteNamed(player, text, tr);
    }

    @Override
    public CompletableFuture<Result<String>> warn(String player, String reason) {
        return notes.warnNamed(player, reason, tr);
    }

    @Override
    public CompletableFuture<Result<List<String>>> notes(String player) {
        if (!guard.mayNote(who)) {
            return PlayerDirectory.completed(Result.failure(moderationForbidden()));
        }
        return notes.notesNamed(player, tr);
    }

    @Override
    public CompletableFuture<Result<String>> forget(String player) {
        if (!guard.mayForget(who)) {
            return PlayerDirectory.completed(Result.failure(moderationForbidden()));
        }
        return notes.forgetNamed(player, tr);
    }

    @Override
    public CompletableFuture<Result<String>> report(String player, String reason, String text) {
        return notes.reportNamed(player, reason, text, tr);
    }

    @Override
    public CompletableFuture<Result<String>> reports() {
        return PlayerDirectory.completed(notes.staffReports().map(this::reportLines));
    }

    /** One line per report, open ones first, with the copied chat lines shown beneath. */
    private String reportLines(List<PlayerReport> reports) {
        if (reports.isEmpty()) {
            return tr.t("controlcore.moderation.inbox_empty");
        }
        StringBuilder out = new StringBuilder();
        for (PlayerReport report : reports) {
            out.append(report.at().toString().substring(0, 16)).append(' ');
            out.append(tr.translate(Text.key(
                            "controlcore.moderation.report_line", "[{status}] {reporter} reported {reported}: {reason}")
                    .with(
                            "status",
                            tr.translate(ReportTexts.status(report.status())),
                            "reporter",
                            listing.nameOf(report.reporter()),
                            "reported",
                            listing.nameOf(report.reported()),
                            "reason",
                            tr.translate(ReportTexts.reason(report.reason())))));
            if (!report.text().isBlank()) {
                out.append(" — ").append(report.text());
            }
            out.append('\n');
            for (PlayerReport.ReportLine line : report.lines()) {
                out.append("    ")
                        .append(line.at().toString().substring(0, 16))
                        .append(' ')
                        .append(listing.nameOf(line.player()))
                        .append(": ")
                        .append(line.text())
                        .append('\n');
            }
        }
        return out.toString();
    }

    private static Error moderationForbidden() {
        return Error.forbidden(
                "Moderation.Forbidden",
                net.ofatech.controlcore.domain.model.text.Text.key(
                        "controlcore.errors.moderation.forbidden", "You are not allowed to do that."));
    }

    @Override
    public CompletableFuture<Result<Details>> details(String id) {
        Optional<PlayerId> found = PlayerDirectory.parse(id);
        if (found.isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.unknown(PlayerDirectory.clean(id))));
        }
        if (!guard.mayInspect(who)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.forbidden()));
        }
        return listing.details(who, found.get(), guard.mayInspectInventoryOf(who, found.get()), tr)
                .thenApply(result -> result.map(details -> withWarnings(withNotes(details, found.get()), found.get())));
    }

    /** The staff notes come last. {@code noteLines} refuses who may not read them, and then nothing is added. */
    private Details withNotes(Details details, PlayerId player) {
        Result<List<String>> found = notes.noteLines(player, tr);
        boolean unreadable = found.isFailure() && found.error().code().equals("Moderation.NotRead");
        if ((found.isFailure() && !unreadable)
                || (found.isSuccess() && found.value().isEmpty())) {
            return details;
        }
        List<Line> lines = new java.util.ArrayList<>(details.lines());
        lines.add(new Line(tr.t("controlcore.moderation.notes_heading"), true));
        if (unreadable) {
            lines.add(new Line(tr.t("controlcore.moderation.notes_unreadable"), false));
        } else {
            found.value().forEach(text -> lines.add(new Line(text, false)));
        }
        return new Details(details.title(), lines);
    }

    private Details withWarnings(Details details, PlayerId player) {
        if (!notes.mayWarn()) {
            return details;
        }
        var found = notes.warnings(player);
        if (found.isSuccess() && found.value().isEmpty()) {
            return details;
        }
        List<Line> lines = new java.util.ArrayList<>(details.lines());
        lines.add(new Line(tr.t("controlcore.moderation.warnings"), true));
        if (found.isFailure()) {
            lines.add(new Line(tr.t("controlcore.moderation.warnings_unreadable"), false));
        } else {
            found.value().forEach(warning -> lines.add(new Line(notes.warningLine(warning, tr), false)));
        }
        return new Details(details.title(), lines);
    }

    @Override
    public CompletableFuture<Result<Profile>> profile(String id) {
        Optional<PlayerId> found = PlayerDirectory.parse(id);
        if (found.isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.unknown(PlayerDirectory.clean(id))));
        }
        if (!guard.mayInspect(who)) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.forbidden()));
        }
        return listing.profile(
                        who,
                        found.get(),
                        deathRules,
                        guard.mayChangeDeathRules(who),
                        guard.mayInspectInventoryOf(who, found.get()),
                        tr)
                .thenApply(Result::success);
    }

    @Override
    public Result<List<String>> movement(String id) {
        Optional<PlayerId> found = PlayerDirectory.parse(id);
        if (found.isEmpty()) {
            return Result.failure(PlayerErrors.unknown(PlayerDirectory.clean(id)));
        }
        if (!guard.mayInspect(who)) {
            return Result.failure(PlayerErrors.forbidden());
        }
        return listing.movement(who, found.get(), tr)
                .<Result<List<String>>>map(Result::success)
                .orElseGet(() -> Result.failure(PlayerErrors.notOnline(listing.nameOf(found.get()))));
    }

    @Override
    public Details chat() {
        return guard.mayInspect(who)
                ? listing.chatView(who, tr)
                : new Details(tr.t("controlcore.players.chat.title"), List.of());
    }

    @Override
    public CompletableFuture<Result<Inventory>> inventory(String id) {
        Optional<PlayerId> found = PlayerDirectory.parse(id);
        if (found.isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.unknown(PlayerDirectory.clean(id))));
        }
        Optional<Error> refused = inventoryRefusal(found.get());
        return refused.isPresent()
                ? PlayerDirectory.completed(Result.failure(refused.get()))
                : listing.inventory(who, found.get());
    }

    @Override
    public CompletableFuture<Result<String>> openInventory(String id) {
        if (who.isEmpty()) {
            return PlayerDirectory.completed(Result.failure(PlayerErrors.playersOnly()));
        }
        return byId(id, found -> {
            Optional<Error> refused = inventoryRefusal(found);
            return refused.isPresent()
                    ? PlayerDirectory.completed(Result.failure(refused.get()))
                    : control.openInventory(who.get(), found, tr);
        });
    }

    private Optional<Error> inventoryRefusal(PlayerId owner) {
        if (guard.mayLookInto(who, owner)) {
            return Optional.empty();
        }
        if (!guard.mayInspect(who) || !guard.may(who, PlayerRights.INVENTORY)) {
            return Optional.of(PlayerErrors.forbidden());
        }
        return Optional.of(PlayerErrors.protectedAdmin(listing.nameOf(owner)));
    }

    @Override
    public List<ChatLine> recentChat() {
        return guard.mayInspect(who) ? listing.recentChat(who) : List.of();
    }

    @Override
    public Subscription onChange(Runnable listener) {
        return changes.onChange(listener);
    }

    private CompletableFuture<Result<String>> byId(
            String id, Function<PlayerId, CompletableFuture<Result<String>>> work) {
        return PlayerDirectory.parse(id)
                .map(work)
                .orElse(PlayerDirectory.completed(Result.failure(PlayerErrors.failed())));
    }
}
