package net.ofatech.controlcore.domain.ports.game;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.model.PlayerId;

public interface PlayerData {

    Optional<String> get(PlayerId player, String key);

    void put(PlayerId player, String key, String value);

    void remove(PlayerId player, String key);

    /** False when the stored data could not be opened, so changes are not kept. */
    boolean writable();

    /** Writes every change to disk now. False when that failed; the changes stay in memory for the next try. */
    boolean flush();

    Map<PlayerId, Map<String, String>> all();

    /** The keys stored for one player, without copying what the other players have. */
    Set<String> keys(PlayerId player);
}
