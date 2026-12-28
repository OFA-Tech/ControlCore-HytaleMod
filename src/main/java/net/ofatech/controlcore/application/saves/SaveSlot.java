package net.ofatech.controlcore.application.saves;

import java.nio.file.Path;
import java.util.Map;
import java.util.Optional;
import net.ofatech.controlcore.application.persistence.PlayerDataService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.config.SaveFiles.Stored;
import net.ofatech.controlcore.domain.ports.game.PlayerData;

/** Where one save is kept. */
interface SaveSlot {

    Stored read();

    boolean write(String text);

    /** The new content never got as far as {@link #write}. */
    default void notMade() {}

    /** Puts what was written on disk, if {@link #write} did not do that yet. */
    boolean flush();

    boolean copy(int version);

    /** Where the damaged save is now, a file or a player data key, or empty if it could not be moved. */
    Optional<String> moveAside();

    record InFile(SaveFiles files, Path file) implements SaveSlot {

        @Override
        public Stored read() {
            return files.read(file);
        }

        @Override
        public boolean write(String text) {
            return files.write(file, text);
        }

        @Override
        public void notMade() {
            files.notMade(file);
        }

        @Override
        public boolean flush() {
            return true;
        }

        @Override
        public boolean copy(int version) {
            return files.copy(file, version);
        }

        @Override
        public Optional<String> moveAside() {
            return files.moveAside(file);
        }
    }

    record InPlayerData(PlayerData data, PlayerId player, String key) implements SaveSlot {

        @Override
        public Stored read() {
            if (!data.writable()) {
                return new Stored.Unopened();
            }
            return data.get(player, key).<Stored>map(Stored.Content::new).orElseGet(Stored.Missing::new);
        }

        @Override
        public boolean write(String text) {
            data.put(player, key, text);
            return true;
        }

        @Override
        public boolean flush() {
            return data.flush();
        }

        @Override
        public boolean copy(int version) {
            keep(PlayerDataService.COPIES + "v" + version);
            return true;
        }

        @Override
        public Optional<String> moveAside() {
            String kept = keep(PlayerDataService.DAMAGED + "1");
            data.remove(player, key);
            return Optional.of(kept);
        }

        private String keep(String prefix) {
            String text = data.get(player, key).orElseThrow();
            Map<String, String> all = data.all().getOrDefault(player, Map.of());
            String name = prefix + ":" + key;
            for (int next = 2; all.containsKey(name) && !all.get(name).equals(text); next++) {
                name = prefix + "-" + next + ":" + key;
            }
            data.put(player, name, text);
            return name;
        }
    }
}
