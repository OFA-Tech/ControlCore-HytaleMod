package net.ofatech.controlcore.application.persistence;

import com.google.auto.service.AutoService;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import net.ofatech.controlcore.api.PlayerDataApi;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;

@AutoService(PlayerDataApi.class)
public final class PlayerDataService implements PlayerDataApi {

    /** Start of the keys that hold copies made before an upgrade. */
    public static final String COPIES = "save-copy:";
    /** Start of the keys that hold damaged values. */
    public static final String DAMAGED = "save-damaged:";

    /** The id ControlCore keeps its own player values and files under. */
    public static final String OWN_ID = "controlcore";

    private static final String MODS = "mod:";
    /** Where ControlCore keeps its own player saves: the Guide, the favourites, the waiting list. */
    private static final String OWN = MODS + "controlcore:";

    private final PlayerData data;
    private final Log log;

    public PlayerDataService(PlayerData data, Log log) {
        this.data = data;
        this.log = log;
    }

    /**
     * Refuses the id ControlCore keeps its own player values and files under. It is called at the entrances a mod
     * can reach; ControlCore's own code goes through {@link #stored} and {@code SavesService}, which do not ask.
     *
     * @param modId the id a mod gave
     * @throws DomainException if it is {@value #OWN_ID}, spaces around it do not matter
     */
    public static void refuseOwnId(String modId) {
        if (modId != null && modId.strip().equals(OWN_ID)) {
            throw new DomainException("The mod id \"" + OWN_ID + "\" is ControlCore's own: a mod cannot read, write"
                    + " or open saves under it. Use your own id.");
        }
    }

    @Override
    public Optional<String> get(PlayerId player, String modId, String key) {
        refuseOwnId(modId);
        return data.get(Guard.notNull(player, "player"), stored(modId, key));
    }

    @Override
    public void put(PlayerId player, String modId, String key, String value) {
        refuseOwnId(modId);
        data.put(Guard.notNull(player, "player"), stored(modId, key), Guard.notNull(value, "value"));
    }

    @Override
    public void remove(PlayerId player, String modId, String key) {
        refuseOwnId(modId);
        data.remove(Guard.notNull(player, "player"), stored(modId, key));
    }

    @Override
    public void removeAll(String modId, PlayerId player) {
        String prefix = prefix(modId);
        Guard.notNull(player, "player");
        if (prefix.equals(OWN)) {
            // The id is compared the way the keys are made, after the spaces around it are cut off.
            log.warn("playerData().removeAll(\"controlcore\", ...) was ignored: those values are ControlCore's own"
                    + " (the Guide, favourites and waiting list) and no mod may erase them.");
            return;
        }
        erase(player, key -> original(key).startsWith(prefix));
    }

    @Override
    @Deprecated
    public void removeAll(PlayerId player) {
        erase(
                player,
                key -> !original(key).startsWith(OWN)
                        && (key.startsWith(MODS) || key.startsWith(COPIES) || key.startsWith(DAMAGED)));
    }

    private void erase(PlayerId player, Predicate<String> which) {
        data.all().getOrDefault(Guard.notNull(player, "player"), Map.of()).keySet().stream()
                .filter(which)
                .forEach(key -> data.remove(player, key));
        data.flush();
    }

    // A copy or damaged value is named "<kind>:<version>:<the key it came from>".
    private static String original(String key) {
        return key.startsWith(COPIES) || key.startsWith(DAMAGED)
                ? key.substring(key.indexOf(':', key.indexOf(':') + 1) + 1)
                : key;
    }

    @Override
    public Set<String> keys(PlayerId player, String modId) {
        refuseOwnId(modId);
        String prefix = prefix(modId);
        return data.all().getOrDefault(Guard.notNull(player, "player"), Map.of()).keySet().stream()
                .filter(key -> key.startsWith(prefix))
                .map(key -> key.substring(prefix.length()))
                .collect(Collectors.toUnmodifiableSet());
    }

    // The "mod:" prefix keeps mods out of ControlCore's own keys, and no ":" in the id keeps them out of each other's.
    public static String stored(String modId, String key) {
        String prefix = prefix(modId);
        Guard.notBlank(key, "key");
        return prefix + key.strip();
    }

    private static String prefix(String modId) {
        Guard.notBlank(modId, "modId");
        if (modId.contains(":")) {
            throw new DomainException("A mod id cannot contain ':' (" + modId + ")");
        }
        return MODS + modId.strip() + ":";
    }
}
