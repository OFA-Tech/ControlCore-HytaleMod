package net.ofatech.controlcore.domain.model.history;

import java.time.Instant;
import java.util.Optional;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;

public record ChangeRecord(
        long id,
        Instant at,
        Actor actor,
        Source source,
        Kind kind,
        String target,
        String oldValue,
        String newValue,
        boolean restart,
        long undoes,
        Optional<ModEntry> mod) {

    public enum Kind {
        SETTING,
        SERVER_CONFIG,
        SERVER_KEYS,
        CUSTOM_BIND,
        PERMISSION,
        MOD,
        BAN,
        PLAYER,
        GAME_ACTION,
        MAINTENANCE,
        ANNOUNCEMENT,
        BACKUP,
        SAVE,
        SHORTCUT,
        CLAIM,
        FREQUENCY,
        SLOWDOWN,
        WARP,
        SPAWN,
        TIME,
        WEATHER,
        MOD_ACTION,
        /** An automation rule was turned off by the loop breaker; shown by its name, no rollback. */
        AUTOMATION,
        /** A world default or server default of a layered player setting was set or reset. */
        LAYER,
        /** A snapshot written to a file or saved from one; no rollback. */
        SNAPSHOT_FILE,
        /** A command alias; the values are the command before and after. */
        ALIAS
    }

    public enum Source {
        PANEL,
        COMMAND,
        API,
        ROLLBACK,
        SNAPSHOT,
        OUTSIDE,
        AUTOMATION
    }

    public record Actor(Optional<PlayerId> player, String name) {

        public static final Actor MOD = new Actor(Optional.empty(), "");

        public Actor {
            Guard.notNull(player, "player");
            name = name == null ? "" : name;
        }

        public static Actor player(PlayerId player, String name) {
            return new Actor(Optional.of(player), name);
        }

        public static Actor console(String name) {
            return new Actor(Optional.empty(), name == null || name.isBlank() ? "Console" : name);
        }

        public boolean isMod() {
            return player.isEmpty() && name.isEmpty();
        }
    }

    public ChangeRecord {
        Guard.notNull(at, "at");
        Guard.notNull(actor, "actor");
        Guard.notNull(source, "source");
        Guard.notNull(kind, "kind");
        Guard.notNull(target, "target");
        oldValue = oldValue == null ? "" : oldValue;
        newValue = newValue == null ? "" : newValue;
        mod = mod == null ? Optional.empty() : mod;
    }

    /** A change that no other mod recorded. */
    public ChangeRecord(
            long id,
            Instant at,
            Actor actor,
            Source source,
            Kind kind,
            String target,
            String oldValue,
            String newValue,
            boolean restart,
            long undoes) {
        this(id, at, actor, source, kind, target, oldValue, newValue, restart, undoes, Optional.empty());
    }

    /**
     * Whether only admins may see this: claims, frequencies, slowdown protection, and what a mod marked so. A listener
     * that shows changes to players must leave these out.
     *
     * @return whether it is for admins only
     * @since API 2.11.0
     */
    public boolean adminOnly() {
        return switch (kind) {
            case CLAIM, FREQUENCY, SLOWDOWN -> true;
            default -> mod.map(ModEntry::adminOnly).orElse(false);
        };
    }

    public boolean isRollback() {
        return undoes > 0;
    }
}
