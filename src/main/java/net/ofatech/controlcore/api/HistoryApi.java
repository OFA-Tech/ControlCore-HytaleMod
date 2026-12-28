package net.ofatech.controlcore.api;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The change history: who changed which setting, key, permission, mod or player and when, as in the control
 * panel's History tab and {@code /cc-history}. Get it with {@link ControlCoreApi#history()}.
 *
 * <p>The API acts with full rights, like the console, and a rollback shows in the history as made by a mod.
 * {@link #actingFor(PlayerId)} gives the same API with a player's rights.
 *
 * @since API 2.4.0
 */
public interface HistoryApi {

    /**
     * Returns this API acting for a player, with the rights they have in the History tab: seeing it needs
     * {@code ofatech.controlcore.history} (or admin), rolling back needs {@code ofatech.controlcore.history.rollback} (or admin) and, for settings, the right to change that setting,
     * some changes (keys, permissions, bans) only admins may roll back, and only admins may clear the history. Changes to
     * land claims only admins see. The history records the player as the one who rolled a change back.
     *
     * @param player the player whose rights apply
     * @return the history API restricted to {@code player}'s rights
     * @throws NullPointerException if {@code player} is {@code null}
     */
    HistoryApi actingFor(PlayerId player);

    /**
     * Lists recorded changes, newest first.
     *
     * @param kind only changes of this kind; empty for every kind
     * @param search only changes whose name, who, target, values, source or {@code #number} contain this text
     *     (case does not matter); {@code null} or blank for all
     * @param limit the most changes to return; 0 or less for no limit
     * @return the matching changes; empty if this API may not see the history
     */
    List<Change> list(Optional<Kind> kind, String search, int limit);

    /**
     * Rolls a change back: sets the old value again, recorded as a new change.
     *
     * @param id the change's number
     * @return a confirmation message, or an error such as {@code History.Unknown}, {@code History.Forbidden},
     *     {@code History.AdminOnly} or {@code History.AlreadyRolledBack}
     */
    Result<String> rollback(long id);

    /**
     * Rolls a change back like {@link #rollback}, but never holds the calling thread: undoing a spawn or weather
     * change needs the world's own thread, so the answer comes when that world has done it. Use this from a world's
     * thread or an event handler, where {@link #rollback} could wait on a world that is waiting on you.
     *
     * @param id the change's number
     * @return the answer {@link #rollback} would give, possibly later
     * @since API 2.14.0
     */
    default java.util.concurrent.CompletionStage<Result<String>> rollbackLater(long id) {
        return java.util.concurrent.CompletableFuture.completedFuture(rollback(id));
    }

    /**
     * Deletes changes older than some days.
     *
     * @param days the age in days; changes newer than this are kept
     * @return a message with the number of changes deleted, or {@code History.ClearForbidden}
     */
    Result<String> clearOlderThan(int days);

    /**
     * Deletes every recorded change.
     *
     * @return a message with the number of changes deleted, or {@code History.ClearForbidden}
     */
    Result<String> clearAll();

    /**
     * Writes down something another mod did, such as "started an eclipse". The entry always shows the mod first, and
     * cannot be rolled back: use the other {@code record} for one that can. {@code before} may equal {@code after}.
     *
     * <p>Limits: the mod must be installed and running; {@code target} at most 100 characters; {@code before},
     * {@code after}, the text and its key at most 200, and the key not one of {@code controlcore.}; at most 8 text
     * parameters of 100; no control, line break or text direction characters. A mod may make 30 calls a minute and
     * record 2000 entries a day; its newest 200 are listed, and 1000 of all mods together. The id is taken on trust.
     *
     * @param modId the recording mod, as {@code Group:Name}
     * @param player the player who did it, if one did; through {@link #actingFor} it is always that player
     * @param target what it happened to, for example {@code world:default}
     * @param what what happened, shown in the reader's language; the English fallback is shown when the mod is gone
     * @param before the value before, or empty
     * @param after the value after, or empty
     * @param adminOnly whether only admins may see it
     * @return the change's number, or {@code History.UnknownMod}, {@code History.BadEntry}, {@code History.Forbidden}
     *     (another player through {@code actingFor}), {@code History.TooMany} or {@code History.Loop} (called by a
     *     listener while it is told about a mod's entry)
     * @since API 2.11.0
     */
    Result<Long> record(
            String modId,
            Optional<PlayerId> player,
            String target,
            Text what,
            String before,
            String after,
            boolean adminOnly);

    /**
     * {@link #record(String, Optional, String, Text, String, String, boolean)} for something the mod can undo: an
     * admin can then roll the entry back, which calls the mod's {@link #onRollback handler}.
     *
     * @param undo what the handler needs to undo it, at most 1000 characters; never shown, but listeners of
     *     {@code ChangeRecorded} can read it. Blank for an entry that can't be undone
     * @since API 2.14.0
     */
    Result<Long> record(
            String modId,
            Optional<PlayerId> player,
            String target,
            Text what,
            String before,
            String after,
            boolean adminOnly,
            String undo);

    /**
     * Sets who undoes a mod's entries. Set it again after every start. A newer handler for the same mod replaces the
     * older one, and closing the older one then changes nothing.
     *
     * <p>Only admins can roll a mod's entry back. It is refused with {@code History.ModGone} while the mod has no
     * handler or is not running, and with {@code History.Changed} while a newer entry of the same mod and target that
     * can itself be undone still stands. A newer entry without an undo does not block, and neither does anything changed
     * outside History: check the current value in the handler, and answer a failure if it is no longer as the entry left
     * it.
     *
     * @param modId the mod, as given to {@code record}
     * @param handler the handler
     * @return closing it removes the handler
     * @since API 2.14.0
     */
    Subscription onRollback(String modId, UndoHandler handler);

    /**
     * Undoes a mod's entry. It runs on the thread of whoever rolls back, often a world's thread, so it must answer at
     * once. A success records the rollback in History; a failure, {@code null} or an exception leaves the entry as it
     * was, and the failure's text is shown to the admin.
     *
     * @since API 2.14.0
     */
    @FunctionalInterface
    interface UndoHandler {
        Result<?> undo(UndoRequest request);
    }

    /**
     * A rollback a mod is asked for.
     *
     * @param id the entry's number
     * @param admin the admin who asked; empty for the console or a mod
     * @param target the entry's target
     * @param before the entry's value before
     * @param after the entry's value after
     * @param undo what the mod recorded with it
     * @since API 2.14.0
     */
    record UndoRequest(long id, Optional<PlayerId> admin, String target, String before, String after, String undo) {}

    /** What a change changed. */
    enum Kind {
        /** A setting registered by a mod (server setting or player preference). */
        SETTING,
        /** A {@code config.json} or world key. */
        SERVER_CONFIG,
        /** The server's keys of a key action. */
        SERVER_KEYS,
        /** A custom bind. */
        CUSTOM_BIND,
        /** A permission rule. */
        PERMISSION,
        /** A mod turned on or off. */
        MOD,
        /** A ban. */
        BAN,
        /** A player: whitelist, groups, mute, freeze or game mode. */
        PLAYER,
        /** The game action mode of a key action. */
        GAME_ACTION,
        /**
         * Maintenance mode turned on or off.
         *
         * @since API 2.5.0
         */
        MAINTENANCE,
        /**
         * A rotating announcement, their order or their settings.
         *
         * @since API 2.5.0
         */
        ANNOUNCEMENT,
        /**
         * A backup made or deleted, or its restore planned, cancelled or applied at startup.
         *
         * @since API 2.5.0
         */
        BACKUP,
        /**
         * A copy of a save, made before its upgrade, was deleted.
         *
         * @since API 2.7.0
         */
        SAVE,
        /**
         * A shortcut on Home.
         *
         * @since API 2.8.0
         */
        SHORTCUT,
        /**
         * A land claim, a player's limit, or an admin's right to work in all claims.
         *
         * @since API 2.10.0
         */
        CLAIM,
        /**
         * A frequency. Only admins see these.
         *
         * @since API 2.10.0
         */
        FREQUENCY,
        /**
         * A step of slowdown protection, or a pause. These cannot be rolled back.
         *
         * @since API 2.11.0
         */
        SLOWDOWN,
        /**
         * A warp set or removed through ControlCore's screen or API, with the whole warp before and after. These can
         * be rolled back by an admin who also holds Hytale's warp permission; one from before the whole warp was kept
         * cannot.
         *
         * @since API 2.14.0
         */
        WARP,
        /**
         * A world's spawn set or cleared through ControlCore's screen or API, with the world's whole own provider
         * before and after. These can be rolled back by an admin who also holds Hytale's spawn permission; one from
         * before the whole provider was kept cannot.
         *
         * @since API 2.14.0
         */
        SPAWN,
        /**
         * A world's time or pause changed through ControlCore's screen or API. These cannot be undone.
         *
         * @since API 2.14.0
         */
        TIME,
        /**
         * A world's forced weather changed through ControlCore's screen or API, with the weather and the saved weather
         * before and after. These can be rolled back by an admin who also holds Hytale's weather permission, forced and
         * saved each as they were; one from before both were kept cannot.
         *
         * @since API 2.14.0
         */
        WEATHER,
        /**
         * Something another mod did, written with {@link #record}. Only those recorded with an undo can be rolled
         * back.
         *
         * @since API 2.11.0
         */
        MOD_ACTION,
        /**
         * A snapshot exported to a file or imported from one. These cannot be rolled back.
         *
         * @since API 2.27.0
         */
        SNAPSHOT_FILE,
        /**
         * An automation rule switched off by the loop breaker. Cannot be rolled back.
         *
         * @since API 2.26.0
         */
        AUTOMATION,
        /**
         * A world default or server default of a layered player setting.
         *
         * @since API 2.26.0
         */
        LAYER,
        /**
         * A command alias added or removed.
         *
         * @since API 2.27.0
         */
        ALIAS
    }

    /** Where a change was made. */
    enum Source {
        /** The control panel. */
        PANEL,
        /** A command. */
        COMMAND,
        /** A mod, through this API. */
        API,
        /** A rollback. */
        ROLLBACK,
        /** Restoring a snapshot or switching profile. */
        SNAPSHOT,
        /** Outside ControlCore, for example an edited file. */
        OUTSIDE,
        /** An automation rule. */
        AUTOMATION
    }

    /**
     * A recorded change.
     *
     * @param id the change's number
     * @param at when it was made
     * @param kind what it changed
     * @param target the id of what it changed, for example {@code homes:max-homes}
     * @param actor the player who made it; empty for the console or a mod
     * @param who who made it, in the reader's language. An entry a mod recorded reads "Name (Group:Name)", followed
     *     by ", for Bob" when it named a player; another change made by a mod reads "a mod"
     * @param source where it was made
     * @param what what it changed, in the reader's language
     * @param before the value before, as shown in the History tab
     * @param after the value after, as shown in the History tab
     * @param restart whether it takes effect after a restart
     * @param rollback whether it rolled another change back
     * @param rolledBack whether it was rolled back
     * @param canRollback whether this API may roll it back
     */
    record Change(
            long id,
            Instant at,
            Kind kind,
            String target,
            Optional<PlayerId> actor,
            String who,
            Source source,
            String what,
            String before,
            String after,
            boolean restart,
            boolean rollback,
            boolean rolledBack,
            boolean canRollback) {}
}
