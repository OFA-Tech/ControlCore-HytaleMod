package net.ofatech.controlcore.application.saves;

import java.nio.file.Path;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.persistence.PlayerDataService;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class SavesService {

    private final SaveFiles files;
    private final SaveText saveText;
    private final PlayerData data;
    private final Log log;
    private final Map<Path, StoredSave> fileSaves = new ConcurrentHashMap<>();
    private final Map<PlayerKey, StoredSave> playerSaves = new ConcurrentHashMap<>();
    private final Set<String> told = ConcurrentHashMap.newKeySet();

    public SavesService(SaveFiles files, SaveText saveText, PlayerData data, Log log) {
        this.files = files;
        this.saveText = saveText;
        this.data = data;
        this.log = log;
    }

    public Save file(String modId, Path file, SaveFormat format) {
        Guard.notBlank(modId, "modId");
        Path path = Guard.notNull(file, "file").toAbsolutePath().normalize();
        return open(fileSaves, path, new SaveSlot.InFile(files, path), modId.strip() + ": " + path, format);
    }

    public Save player(PlayerId player, String modId, String key, SaveFormat format) {
        String stored = PlayerDataService.stored(modId, key);
        return open(
                playerSaves,
                new PlayerKey(Guard.notNull(player, "player"), stored),
                new SaveSlot.InPlayerData(data, player, stored),
                modId.strip() + ": the player save " + key.strip(),
                format);
    }

    private <K> Save open(Map<K, StoredSave> open, K id, SaveSlot slot, String label, SaveFormat format) {
        Guard.notNull(format, "format").check();
        StoredSave save = open.computeIfAbsent(id, key -> new StoredSave(label, slot, format, saveText, log, told));
        if (save.version() != format.current()) {
            throw new DomainException(
                    label + " is already open with version " + save.version() + ", not " + format.current());
        }
        return save;
    }

    private record PlayerKey(PlayerId player, String key) {}
}
