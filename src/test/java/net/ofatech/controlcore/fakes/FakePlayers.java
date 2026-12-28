package net.ofatech.controlcore.fakes;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.Players;

public final class FakePlayers implements Players {

    private final Map<PlayerId, PlayerInfo> online = new ConcurrentHashMap<>();
    public final Map<PlayerId, String> languages = new ConcurrentHashMap<>();

    @Override
    public Optional<String> language(PlayerId id) {
        return Optional.ofNullable(languages.get(id));
    }

    public final Map<PlayerId, PlayerId> hidden = new ConcurrentHashMap<>();

    @Override
    public boolean hidden(PlayerId viewer, PlayerId other) {
        return other.equals(hidden.get(viewer));
    }

    private final Map<PlayerId, Object> connections = new ConcurrentHashMap<>();

    @Override
    public Optional<Object> connection(PlayerId id) {
        return Optional.ofNullable(connections.get(id));
    }

    public PlayerInfo join(String name) {
        PlayerInfo player = new PlayerInfo(PlayerId.of(UUID.nameUUIDFromBytes(name.getBytes())), name);
        online.put(player.id(), player);
        connections.put(player.id(), new Object());
        return player;
    }

    public void leave(PlayerInfo player) {
        online.remove(player.id());
        connections.remove(player.id());
    }

    @Override
    public Optional<PlayerInfo> find(PlayerId id) {
        return Optional.ofNullable(online.get(id));
    }

    @Override
    public Optional<PlayerInfo> findByName(String name) {
        return online.values().stream()
                .filter(p -> p.name().equalsIgnoreCase(name))
                .findFirst();
    }

    @Override
    public Collection<PlayerInfo> online() {
        return List.copyOf(online.values());
    }
}
