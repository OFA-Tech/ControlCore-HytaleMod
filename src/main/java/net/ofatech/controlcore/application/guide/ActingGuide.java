package net.ofatech.controlcore.application.guide;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.ofatech.controlcore.api.GuideApi;
import net.ofatech.controlcore.application.players.ActingPlayers;
import net.ofatech.controlcore.application.players.ActingPlayers.Acting;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideChapter;
import net.ofatech.controlcore.domain.model.guide.GuideEntry;
import net.ofatech.controlcore.domain.model.guide.GuideHit;
import net.ofatech.controlcore.domain.result.Result;

/** The Guide as one player may use it. Rights are asked at every call. */
final class ActingGuide implements GuideApi {

    private final GuideService guide;
    private final Acting who;

    ActingGuide(GuideService guide, Acting who) {
        this.guide = guide;
        this.who = who;
    }

    @Override
    public GuideApi actingFor(PlayerId player) {
        return guide.actingFor(player);
    }

    @Override
    public Result<Void> register(String modId, GuideChapter chapter) {
        return who.admin() ? who.run(() -> guide.register(modId, chapter)) : adminsOnly();
    }

    @Override
    public Result<Void> unregister(String modId, String chapterId) {
        return who.admin() ? who.run(() -> guide.unregister(modId, chapterId)) : adminsOnly();
    }

    @Override
    public List<GuideChapter> chapters() {
        return guide.chapters();
    }

    @Override
    public Optional<GuideEntry> entry(String id) {
        return guide.entry(id);
    }

    @Override
    public Result<Void> unlock(PlayerId player, String key) {
        return who.admin() ? who.run(() -> guide.unlock(player, key)) : adminsOnly();
    }

    @Override
    public Result<Void> lock(PlayerId player, String key) {
        return who.admin() ? who.run(() -> guide.lock(player, key)) : adminsOnly();
    }

    /** Another player's locks are shown to an admin only. */
    @Override
    public Set<String> unlocked(PlayerId player) {
        return who.ownOrAdmin(player) ? guide.unlocked(player) : Set.of();
    }

    /** A search is for oneself: another player's locks are never used. */
    @Override
    public CompletableFuture<Result<List<GuideHit>>> search(PlayerId player, String query) {
        return who.own(player)
                ? guide.search(player, query)
                : CompletableFuture.completedFuture(Result.success(List.of()));
    }

    @Override
    public Result<Void> bookmark(PlayerId player, String entryId) {
        return who.own(player) ? who.run(() -> guide.bookmark(player, entryId)) : ownOnly();
    }

    @Override
    public Result<Void> unbookmark(PlayerId player, String entryId) {
        return who.own(player) ? who.run(() -> guide.unbookmark(player, entryId)) : ownOnly();
    }

    @Override
    public List<String> bookmarks(PlayerId player) {
        return who.own(player) ? guide.bookmarks(player) : List.of();
    }

    @Override
    public Optional<String> lastRead(PlayerId player) {
        return who.own(player) ? guide.lastRead(player) : Optional.empty();
    }

    @Override
    public Result<Void> open(PlayerId player, String entryId) {
        return who.own(player) ? who.run(() -> guide.open(player, entryId)) : ownOnly();
    }

    private static Result<Void> adminsOnly() {
        return ActingPlayers.forbidden("Guide", ActingPlayers.ADMINS);
    }

    private static Result<Void> ownOnly() {
        return ActingPlayers.forbidden("Guide", ActingPlayers.OWN);
    }
}
