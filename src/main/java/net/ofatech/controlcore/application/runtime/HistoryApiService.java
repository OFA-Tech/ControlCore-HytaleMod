package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import net.ofatech.controlcore.api.HistoryApi;
import net.ofatech.controlcore.application.history.ChangeHistory;
import net.ofatech.controlcore.application.history.HistoryCommand;
import net.ofatech.controlcore.application.history.HistoryEditor;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.application.text.Texts;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord;
import net.ofatech.controlcore.domain.model.history.HistoryView;
import net.ofatech.controlcore.domain.model.history.ModEntry;
import net.ofatech.controlcore.domain.model.text.Names;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.mods.ModCatalog;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(HistoryApi.class)
public final class HistoryApiService implements HistoryApi {

    private final HistoryEditor editor;
    private final Texts texts;
    private final PlayerDirectory directory;
    private final ChangeHistory history;
    private final ModCatalog mods;
    private final ApiActor actor;

    public HistoryApiService(
            HistoryEditor editor, Texts texts, PlayerDirectory directory, ChangeHistory history, ModCatalog mods) {
        this(editor, texts, directory, history, mods, ApiActor.MOD);
    }

    private HistoryApiService(
            HistoryEditor editor,
            Texts texts,
            PlayerDirectory directory,
            ChangeHistory history,
            ModCatalog mods,
            ApiActor actor) {
        this.history = history;
        this.mods = mods;
        this.editor = editor;
        this.texts = texts;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public HistoryApi actingFor(PlayerId player) {
        return new HistoryApiService(editor, texts, directory, history, mods, ApiActor.of(player, directory));
    }

    @Override
    public List<Change> list(Optional<Kind> kind, String search, int limit) {
        if (!editor.maySee(actor.who())) {
            return List.of();
        }
        String filter = search == null ? "" : search.strip().toLowerCase(Locale.ROOT);
        return editor.listed(tr(), actor.who()).stream()
                .filter(listed -> kind.isEmpty()
                        || listed.entry().kind().name().equals(kind.get().name()))
                .filter(listed -> HistoryCommand.matches(listed.entry(), filter))
                .limit(limit > 0 ? limit : Long.MAX_VALUE)
                .map(listed -> change(listed.entry(), listed.record()))
                .toList();
    }

    @Override
    public Result<String> rollback(long id) {
        return actor.run(() -> editor.rollback(id, actor.who(), actor.actor(), tr()));
    }

    @Override
    public java.util.concurrent.CompletionStage<Result<String>> rollbackLater(long id) {
        return actor.run(() -> editor.rollbackLater(id, actor.who(), actor.actor(), tr()));
    }

    @Override
    public Result<String> clearOlderThan(int days) {
        return editor.clear(Optional.of(Duration.ofDays(Math.max(0, days))), actor.who(), tr());
    }

    @Override
    public Result<String> clearAll() {
        return editor.clear(Optional.empty(), actor.who(), tr());
    }

    @Override
    public Result<Long> record(
            String modId,
            Optional<PlayerId> player,
            String target,
            Text what,
            String before,
            String after,
            boolean adminOnly) {
        return record(modId, player, target, what, before, after, adminOnly, "");
    }

    @Override
    public Subscription onRollback(String modId, UndoHandler handler) {
        Objects.requireNonNull(modId, "modId");
        Objects.requireNonNull(handler, "handler");
        return history.onRollback(modId, handler);
    }

    @Override
    public Result<Long> record(
            String modId,
            Optional<PlayerId> player,
            String target,
            Text what,
            String before,
            String after,
            boolean adminOnly,
            String undo) {
        Objects.requireNonNull(player, "player");
        // The mod's own spelling from here on, so another spelling gets no limits of its own.
        Optional<String> mod = recordingMod(modId);
        if (mod.isEmpty()) {
            return unknownMod();
        }
        Optional<Error> refused = history.admit(mod.get());
        if (refused.isPresent()) {
            return Result.failure(refused.get());
        }
        if (!actor.self(player)) {
            return Result.failure(Error.forbidden(
                    "History.Forbidden",
                    Text.key(
                            "controlcore.errors.history.record_forbidden",
                            "A player's entry can only name that player.")));
        }
        String old = before == null ? "" : before;
        String now = after == null ? "" : after;
        if (!fits(target, 100)
                || !fits(old, 200)
                || !fits(now, 200)
                || !fits(what)
                || undo != null && !fits(undo, 1000)) {
            return Result.failure(Error.validation(
                    "History.BadEntry",
                    Text.key(
                            "controlcore.errors.history.bad_entry",
                            "That entry is too long or holds characters that can't be shown.")));
        }
        ChangeRecord.Actor by = actor.who()
                .or(() -> player)
                .map(id -> ChangeRecord.Actor.player(id, directory.nameOf(id)))
                .orElse(ChangeRecord.Actor.MOD);
        return Result.success(history.recordFromMod(
                by,
                target,
                old,
                now,
                new ModEntry(
                        mod.get(), what, adminOnly, Optional.ofNullable(undo).filter(data -> !data.isBlank()))));
    }

    /** No mod may record under our name. */
    private Optional<String> recordingMod(String modId) {
        if (modId == null || modId.length() > 64) {
            return Optional.empty();
        }
        return mods.runningId(modId)
                .filter(id ->
                        Names.plain(id) && !id.substring(id.indexOf(':') + 1).equalsIgnoreCase("controlcore"));
    }

    private static Result<Long> unknownMod() {
        return Result.failure(Error.validation(
                "History.UnknownMod",
                Text.key(
                        "controlcore.errors.history.unknown_mod",
                        "Only a mod that is installed and running can record.")));
    }

    private static boolean fits(String value, int most) {
        return value != null && value.length() <= most && Names.plain(value);
    }

    private static boolean fits(Text what) {
        return what != null
                && !what.fallback().isBlank()
                && fits(what.fallback(), 200)
                && fits(what.key().orElse(""), 200)
                // Our own texts would let a mod speak as ControlCore.
                && !what.key().orElse("").toLowerCase(Locale.ROOT).startsWith("controlcore.")
                && what.params().size() <= 8
                && what.params().entrySet().stream()
                        .allMatch(param -> fits(param.getKey(), 100) && fits(param.getValue(), 100));
    }

    private Translator tr() {
        return texts.forPlayer(actor.who());
    }

    private static Change change(HistoryView.Entry entry, ChangeRecord record) {
        return new Change(
                entry.id(),
                record.at(),
                Kind.valueOf(record.kind().name()),
                entry.target(),
                record.actor().player(),
                entry.who(),
                Source.valueOf(record.source().name()),
                entry.what(),
                entry.before(),
                entry.after(),
                entry.restart(),
                entry.rollback(),
                entry.rolledBack(),
                entry.canRollback());
    }
}
