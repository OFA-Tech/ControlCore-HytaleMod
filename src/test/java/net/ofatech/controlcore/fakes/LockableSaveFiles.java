package net.ofatech.controlcore.fakes;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;

record LockableSaveFiles(SaveFiles real, Set<String> locked) implements SaveFiles {

    private boolean locked(Path file) {
        return locked.contains(file.getFileName().toString());
    }

    @Override
    public Stored read(Path file) {
        return locked(file) ? new Stored.Unopened() : real.read(file);
    }

    @Override
    public boolean write(Path file, String text) {
        return !locked(file) && real.write(file, text);
    }

    @Override
    public void notMade(Path file) {
        real.notMade(file);
    }

    @Override
    public boolean copy(Path file, int version) {
        return !locked(file) && real.copy(file, version);
    }

    @Override
    public boolean keep(Path file, String label, String text, int kept) {
        return !locked(file)
                && !locked.contains(file.getFileName() + "." + label)
                && real.keep(file, label, text, kept);
    }

    @Override
    public Optional<String> moveAside(Path file) {
        return locked(file) ? Optional.empty() : real.moveAside(file);
    }

    @Override
    public List<Copy> copies(Path file) {
        return real.copies(file);
    }

    @Override
    public boolean delete(Path copy) {
        return real.delete(copy);
    }
}
