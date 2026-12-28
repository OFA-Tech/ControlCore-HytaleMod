package net.ofatech.controlcore.application.saves;

import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BooleanSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.DamagedSave;
import net.ofatech.controlcore.api.ProtectedSave;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveCopy;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.persistence.PlayerDataService;
import net.ofatech.controlcore.domain.guard.DomainException;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import net.ofatech.controlcore.domain.ports.game.PlayerData;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

public final class SavesService {

    private static final String CONTROLCORE = "controlcore";
    private static final Pattern PLAYER_COPY = Pattern.compile(
            Pattern.quote(PlayerDataService.COPIES) + "v(\\d{1,9})(?:-\\d+)?:mod:([^:]+):(.+)", Pattern.DOTALL);

    private final SaveFiles files;
    private final SaveText saveText;
    private final PlayerData data;
    private final OwnFiles ownFiles;
    private final Log log;
    private final Map<Path, Opened> fileSaves = new ConcurrentHashMap<>();
    private final Map<PlayerKey, Opened> playerSaves = new ConcurrentHashMap<>();
    private final Set<String> told = ConcurrentHashMap.newKeySet();

    public SavesService(SaveFiles files, SaveText saveText, PlayerData data, OwnFiles ownFiles, Log log) {
        this.files = files;
        this.saveText = saveText;
        this.data = data;
        this.ownFiles = ownFiles;
        this.log = log;
    }

    public Save file(String modId, Path file, SaveFormat format) {
        Guard.notBlank(modId, "modId");
        Path path = Guard.notNull(file, "file").toAbsolutePath().normalize();
        return open(fileSaves, path, new SaveSlot.InFile(files, path), modId.strip(), slashed(path), path + "", format);
    }

    public Save player(PlayerId player, String modId, String key, SaveFormat format) {
        String stored = PlayerDataService.stored(modId, key);
        return open(
                playerSaves,
                new PlayerKey(Guard.notNull(player, "player"), stored),
                new SaveSlot.InPlayerData(data, player, stored),
                modId.strip(),
                key.strip(),
                "the player save " + key.strip(),
                format);
    }

    private <K> Save open(
            Map<K, Opened> open, K id, SaveSlot slot, String modId, String name, String shown, SaveFormat format) {
        Guard.notNull(format, "format").check();
        String label = modId + ": " + shown;
        StoredSave save = open.computeIfAbsent(
                        id, key -> new Opened(modId, name, new StoredSave(label, slot, format, saveText, log, told)))
                .save();
        if (save.version() != format.current()) {
            throw new DomainException(
                    label + " is already open with version " + save.version() + ", not " + format.current());
        }
        return save;
    }

    public List<ProtectedSave> protectedSaves() {
        List<ProtectedSave> found = new ArrayList<>();
        for (OwnFiles.Problem problem : ownFiles.problems()) {
            if (problem.keptAs().isEmpty()) {
                found.add(new ProtectedSave(
                        CONTROLCORE,
                        slashed(problem.file()),
                        problem.newer().isPresent() ? Save.State.NEWER : Save.State.UNREADABLE,
                        problem.newer()
                                .map(newer -> StoredSave.newerReason(newer.found(), newer.current()))
                                .orElse(StoredSave.UNREADABLE_REASON),
                        Set.of()));
            }
        }
        for (Opened opened : fileSaves.values()) {
            opened.save()
                    .problem()
                    .ifPresent(problem -> found.add(new ProtectedSave(
                            opened.modId(), opened.name(), problem.state(), problem.reason(), Set.of())));
        }
        Map<ProtectedSave, Set<PlayerId>> shared = new HashMap<>();
        playerSaves.forEach((key, opened) -> opened.save()
                .problem()
                .ifPresent(problem -> shared.computeIfAbsent(
                                new ProtectedSave(
                                        opened.modId(), opened.name(), problem.state(), problem.reason(), Set.of()),
                                same -> new HashSet<>())
                        .add(key.player())));
        shared.forEach((save, players) ->
                found.add(new ProtectedSave(save.modId(), save.save(), save.state(), save.reason(), players)));
        found.sort(Comparator.comparing(ProtectedSave::modId).thenComparing(ProtectedSave::save));
        return List.copyOf(found);
    }

    /** ControlCore's and mods' files whose last write failed. */
    public List<String> unsaved() {
        List<String> found = new ArrayList<>(
                ownFiles.unsaved().stream().map(SavesService::slashed).toList());
        // A player save has no file of its own, and players.json reaching the disk does not bring back what is missing.
        playerSaves.values().stream()
                .filter(opened -> opened.save().lastWriteFailed())
                .map(opened -> opened.modId() + ": " + opened.name())
                .distinct()
                .sorted()
                .forEach(found::add);
        return List.copyOf(found);
    }

    public List<DamagedSave> damagedSaves() {
        List<DamagedSave> found = new ArrayList<>();
        for (OwnFiles.Problem problem : ownFiles.problems()) {
            problem.keptAs()
                    .ifPresent(kept ->
                            found.add(new DamagedSave(CONTROLCORE, slashed(problem.file()), slashed(kept), Set.of())));
        }
        fileSaves
                .values()
                .forEach(opened -> opened.save()
                        .damaged()
                        .forEach(kept -> found.add(
                                new DamagedSave(opened.modId(), opened.name(), slashed(Path.of(kept)), Set.of()))));
        Map<DamagedSave, Set<PlayerId>> shared = new HashMap<>();
        playerSaves.forEach((key, opened) -> opened.save().damaged().stream()
                // Gone once the player's data is erased.
                .filter(kept -> data.get(key.player(), kept).isPresent())
                .forEach(kept -> shared.computeIfAbsent(
                                new DamagedSave(opened.modId(), opened.name(), kept, Set.of()), same -> new HashSet<>())
                        .add(key.player())));
        shared.forEach(
                (save, players) -> found.add(new DamagedSave(save.modId(), save.save(), save.keptAs(), players)));
        found.sort(Comparator.comparing(DamagedSave::modId)
                .thenComparing(DamagedSave::save)
                .thenComparing(DamagedSave::keptAs));
        return List.copyOf(found);
    }

    public List<SaveCopy> copies() {
        return stored().stream().map(StoredCopy::copy).toList();
    }

    /** Only a copy that is listed right now can be deleted, so an id never works as a path. */
    public Result<SaveCopy> deleteCopy(String id) {
        for (StoredCopy stored : stored()) {
            if (stored.copy().id().equals(id)) {
                return stored.delete().getAsBoolean()
                        ? Result.success(stored.copy())
                        : Result.failure(Error.failure(
                                "Saves.DeleteFailed",
                                Text.key(
                                        "controlcore.errors.saves.delete_failed",
                                        "Could not delete the copy. The server log says why.")));
            }
        }
        return Result.failure(Error.validation(
                "Saves.UnknownCopy", Text.key("controlcore.errors.saves.unknown_copy", "There is no such copy.")));
    }

    private List<StoredCopy> stored() {
        List<StoredCopy> found = new ArrayList<>();
        fileSaves.forEach((path, opened) -> files.copies(path)
                .forEach(copy -> found.add(new StoredCopy(
                        new SaveCopy(
                                id("file:" + copy.path()), opened.modId(), opened.name(), copy.version(), Set.of()),
                        () -> files.delete(copy.path())))));
        Map<String, Set<PlayerId>> players = new HashMap<>();
        data.all()
                .forEach((player, values) -> values.keySet().stream()
                        .filter(key -> key.startsWith(PlayerDataService.COPIES))
                        .forEach(key -> players.computeIfAbsent(key, same -> new HashSet<>())
                                .add(player)));
        players.forEach((key, owners) -> {
            Matcher match = PLAYER_COPY.matcher(key);
            if (match.matches()) {
                SaveCopy copy = new SaveCopy(
                        id("player:" + key), match.group(2), match.group(3), Integer.parseInt(match.group(1)), owners);
                found.add(new StoredCopy(copy, () -> {
                    owners.forEach(player -> data.remove(player, key));
                    data.flush();
                    return true;
                }));
            }
        });
        found.sort(Comparator.comparing((StoredCopy stored) -> stored.copy().modId())
                .thenComparing(stored -> stored.copy().save())
                .thenComparing(stored -> stored.copy().version())
                .thenComparing(stored -> stored.copy().id()));
        return found;
    }

    // Made from the place itself, so an id never moves to another copy when one is deleted.
    private static String id(String place) {
        return UUID.nameUUIDFromBytes(place.getBytes(StandardCharsets.UTF_8))
                .toString()
                .replace("-", "")
                .substring(0, 12);
    }

    private static String slashed(Path path) {
        return path.toString().replace('\\', '/');
    }

    private record Opened(String modId, String name, StoredSave save) {}

    private record StoredCopy(SaveCopy copy, BooleanSupplier delete) {}

    private record PlayerKey(PlayerId player, String key) {}
}
