package net.ofatech.controlcore.infrastructure.persistence;

import java.io.IOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import net.ofatech.controlcore.domain.ports.config.SaveFiles;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class DiskSaveFiles implements SaveFiles {

    private final Log log;

    public DiskSaveFiles(Log log) {
        this.log = log;
    }

    @Override
    public Stored read(Path file) {
        try {
            return new Stored.Content(Files.readString(file));
        } catch (NoSuchFileException e) {
            return new Stored.Missing();
        } catch (CharacterCodingException e) {
            return new Stored.Damaged();
        } catch (IOException e) {
            log.error("Could not open " + file, e);
            return new Stored.Unopened();
        }
    }

    @Override
    public boolean write(Path file, String text) {
        try {
            SafeFile.write(file, writer -> writer.write(text));
            return true;
        } catch (IOException e) {
            log.error("Could not save " + file, e);
            return false;
        }
    }

    @Override
    public boolean copy(Path file, int version) {
        String name = file.getFileName() + ".v" + version;
        Path temporary = file.resolveSibling(name + ".tmp");
        try {
            Path copy = file.resolveSibling(name);
            for (int next = 2; Files.exists(copy); next++) {
                if (Files.mismatch(file, copy) < 0) {
                    return true;
                }
                copy = file.resolveSibling(name + "-" + next);
            }
            Files.copy(file, temporary, StandardCopyOption.REPLACE_EXISTING);
            Files.move(temporary, copy);
            return true;
        } catch (IOException e) {
            log.error("Could not copy " + file + " before its upgrade", e);
            return false;
        }
    }

    @Override
    public Optional<String> moveAside(Path file) {
        try {
            return Optional.of(SafeFile.moveAside(file).toString());
        } catch (IOException e) {
            log.error("Could not move " + file + " aside", e);
            return Optional.empty();
        }
    }
}
