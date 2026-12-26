package net.ofatech.controlcore.application.guide;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import net.ofatech.controlcore.application.controlpanel.ControlPanelService;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.CommandContext;
import net.ofatech.controlcore.domain.ports.command.Reply;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * What the four Guide commands do. Each one asks the same service as the screen does and refuses in the same words
 * when no mod has added a chapter. Nothing here says the name or the id of a mod.
 */
final class GuideCommands {

    private final GuideService guide;
    private final ControlPanelService panel;
    private final Texts texts;

    GuideCommands(GuideService guide, ControlPanelService panel, Texts texts) {
        this.guide = guide;
        this.panel = panel;
        this.texts = texts;
    }

    /** Opens the Guide screen. */
    Result<Reply> open(CommandContext context) {
        return who(context)
                .flatMap(player -> available().flatMap(nothing -> panel.openGuide(player, Optional.empty())))
                .map(opened -> Reply.none());
    }

    /** The search of the screen, answered in the chat when the text is ready. */
    Result<Reply> search(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        return who(context)
                .flatMap(player -> available().flatMap(nothing -> {
                    var asked = guide.search(player, context.string("words"));
                    if (asked.isDone()
                            && !asked.isCompletedExceptionally()
                            && asked.join().isFailure()) {
                        return Result.<Reply>failure(asked.join().error());
                    }
                    return Result.success(Reply.later(asked.thenApply(found -> found.fold(
                            hits -> found(tr, context.string("words").strip(), hits), error -> tr.error(error)))));
                }));
    }

    /** The bookmarks of the screen, as titles. An entry that is locked again shows as ???. */
    Result<Reply> bookmarks(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        return who(context)
                .flatMap(player -> available().map(nothing -> {
                    List<String> names = guide.bookmarks(player).stream()
                            .map(guide::entry)
                            .flatMap(Optional::stream)
                            .map(entry -> guide.opens(player, entry)
                                    ? tr.translate(entry.title())
                                    : tr.t("controlcore.guide.locked"))
                            .toList();
                    return names.isEmpty()
                            ? Reply.of(tr.t("controlcore.guide.cmd.no_bookmarks"))
                            : Reply.of(tr.t(
                                    "controlcore.guide.cmd.bookmarks",
                                    "count",
                                    names.size(),
                                    "list",
                                    names.stream().collect(Collectors.joining(", "))));
                }));
    }

    /** The button of the entry page: adds the bookmark, or takes it off when there already is one. */
    Result<Reply> bookmark(CommandContext context) {
        Translator tr = texts.forSender(context.sender());
        return who(context)
                .flatMap(player -> available()
                        .flatMap(nothing -> guide.find(player, context.string("entry"), tr))
                        .flatMap(entry -> toggle(player, entry, tr)));
    }

    private Result<Reply> toggle(PlayerId player, GuideEntry entry, Translator tr) {
        String title = tr.translate(entry.title());
        if (guide.bookmarks(player).contains(entry.id())) {
            return guide.unbookmark(player, entry.id())
                    .map(done -> Reply.of(tr.t("controlcore.guide.cmd.unbookmarked", "title", title)));
        }
        return guide.bookmark(player, entry.id())
                .map(done -> Reply.of(tr.t("controlcore.guide.cmd.bookmarked", "title", title)));
    }

    private static String found(Translator tr, String query, List<GuideHit> hits) {
        if (hits.isEmpty()) {
            return tr.t("controlcore.guide.nothing_found", "query", query);
        }
        return tr.t("controlcore.guide.cmd.found", "count", hits.size()) + "\n"
                + hits.stream()
                        .map(hit -> hit.title() + " (" + hit.chapterTitle() + ")")
                        .collect(Collectors.joining("\n"));
    }

    private Result<Void> available() {
        return guide.chapters().isEmpty() ? Result.failure(GuideService.nothing()) : Result.success();
    }

    private static Result<PlayerId> who(CommandContext context) {
        return context.sender()
                .player()
                .map(PlayerInfo::id)
                .<Result<PlayerId>>map(Result::success)
                .orElseGet(() -> Result.failure(Error.validation(
                        "Guide.OnlyPlayers",
                        net.ofatech.controlcore.domain.model.text.Text.key(
                                "controlcore.errors.guide.only_players", "Only a player can use the Guide."))));
    }
}
