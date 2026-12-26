package net.ofatech.controlcore.application.guide;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.persistence.PlayerDataService;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.guide.GuideIds;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/**
 * The unlock keys of each player, one saved value per mod. The keys of a player and mod are kept in memory and are read
 * from the saved text again only when that text is not the one ControlCore last read or wrote, which is what a wipe by
 * {@code playerData().removeAll} or an outside edit looks like. A key is a list of at most {@value #LIMIT}.
 */
public final class GuideLocks {

    static final int LIMIT = 1_000;

    private static final SaveFormat FORMAT = SaveFormat.version(1);
    private static final Pattern SAVED = Pattern.compile("\"([^\"\\\\]+)\"");

    /** What a change did. */
    public record Change(Result<Void> result, boolean changed) {}

    private static final class Bucket {
        private final Optional<String> raw;
        private final Set<String> keys;
        private final boolean refused;

        private Bucket(Optional<String> raw, Set<String> keys, boolean refused) {
            this.raw = raw;
            this.keys = keys;
            this.refused = refused;
        }
    }

    private final SavesService saves;
    private final PlayerData data;
    private final Log log;
    private final Map<PlayerId, Map<String, Bucket>> loaded = new HashMap<>();
    private final Set<String> told = ConcurrentHashMap.newKeySet();

    public GuideLocks(SavesService saves, PlayerData data, Log log) {
        this.saves = saves;
        this.data = data;
        this.log = log;
    }

    /** Every key the player has for the given mods and for the mods that sent a key since the server started. */
    public synchronized Set<String> held(PlayerId player, Collection<String> mods) {
        Set<String> names = new HashSet<>(mods);
        names.addAll(loaded.getOrDefault(player, Map.of()).keySet());
        Set<String> all = new HashSet<>();
        names.forEach(mod -> all.addAll(bucket(player, mod).keys));
        return Set.copyOf(all);
    }

    public synchronized boolean has(PlayerId player, String key) {
        return bucket(player, GuideIds.mod(key)).keys.contains(key);
    }

    public Change give(PlayerId player, String key) {
        return change(player, key, true);
    }

    public Change take(PlayerId player, String key) {
        return change(player, key, false);
    }

    private Change change(PlayerId player, String text, boolean add) {
        String key;
        try {
            key = GuideIds.of(text, "unlock key");
        } catch (DomainException e) {
            return new Change(
                    Result.failure(Error.validation(
                            "Guide.InvalidKey",
                            Text.key(
                                            "controlcore.errors.guide.invalid_key",
                                            "'{key}' is not an unlock key. Use modid:key, at most 64 characters.")
                                    .with("key", String.valueOf(text)))),
                    false);
        }
        String mod = GuideIds.mod(key);
        synchronized (this) {
            Bucket bucket = bucket(player, mod);
            Save save = save(player, mod);
            if (bucket.refused) {
                return new Change(save.write(json(bucket.keys)), false);
            }
            if (add == bucket.keys.contains(key)) {
                return new Change(Result.success(), false);
            }
            if (add && bucket.keys.size() >= LIMIT) {
                Text full = Text.key(
                                "controlcore.errors.guide.too_many_unlocks",
                                "{mod} already has {limit} unlock keys for this player, so {key} was not added.")
                        .with("mod", mod, "limit", LIMIT, "key", key);
                if (told.add(mod)) {
                    log.warn("Guide: " + full.fallbackText());
                }
                return new Change(Result.failure(Error.validation("Guide.TooManyUnlocks", full)), false);
            }
            Set<String> next = new HashSet<>(bucket.keys);
            if (add) {
                next.add(key);
            } else {
                next.remove(key);
            }
            Result<Void> written = save.write(json(next));
            if (written.isFailure()) {
                return new Change(written, false);
            }
            loaded.computeIfAbsent(player, id -> new HashMap<>())
                    .put(mod, new Bucket(data.get(player, stored(mod)), Set.copyOf(next), false));
            return new Change(Result.success(), true);
        }
    }

    private Bucket bucket(PlayerId player, String mod) {
        Map<String, Bucket> mine = loaded.computeIfAbsent(player, id -> new HashMap<>());
        Bucket known = mine.get(mod);
        Optional<String> raw = data.get(player, stored(mod));
        if (known != null && known.raw.equals(raw)) {
            return known;
        }
        Save save = save(player, mod);
        Optional<String> body = save.read();
        Save.State state = save.state();
        boolean refused =
                state == Save.State.NEWER || state == Save.State.UPGRADE_FAILED || state == Save.State.UNREADABLE;
        Bucket fresh = new Bucket(data.get(player, stored(mod)), keys(body), refused);
        mine.put(mod, fresh);
        return fresh;
    }

    private static Set<String> keys(Optional<String> body) {
        return body.stream()
                .flatMap(text -> SAVED.matcher(text).results())
                .map(found -> found.group(1))
                .filter(GuideLocks::valid)
                .collect(Collectors.toUnmodifiableSet());
    }

    private static boolean valid(String key) {
        try {
            return GuideIds.of(key, "unlock key").equals(key);
        } catch (DomainException e) {
            return false;
        }
    }

    private static String json(Set<String> keys) {
        return keys.stream().sorted().map(key -> "\"" + key + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    private Save save(PlayerId player, String mod) {
        return saves.player(player, "controlcore", name(mod), FORMAT);
    }

    private static String stored(String mod) {
        return PlayerDataService.stored("controlcore", name(mod));
    }

    private static String name(String mod) {
        return "guide-unlocks:" + mod;
    }
}
