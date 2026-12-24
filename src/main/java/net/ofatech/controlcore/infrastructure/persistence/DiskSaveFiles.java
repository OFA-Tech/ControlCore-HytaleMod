package net.ofatech.controlcore.infrastructure.persistence;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.CharacterCodingException;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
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

    @Override
    public List<Copy> copies(Path file) {
        Path folder = file.getParent();
        if (folder == null || !Files.isDirectory(folder)) {
            return List.of();
        }
        Pattern name = Pattern.compile(Pattern.quote(file.getFileName().toString()) + "\\.v(\\d{1,9})(-\\d+)?");
        try (Stream<Path> files = Files.list(folder)) {
            return files.sorted()
                    .flatMap(path -> {
                        Matcher match = name.matcher(path.getFileName().toString());
                        return match.matches()
                                ? Stream.of(new Copy(path, Integer.parseInt(match.group(1))))
                                : Stream.empty();
                    })
                    .toList();
        } catch (IOException | UncheckedIOException e) {
            log.error("Could not list the copies of " + file, e);
            return List.of();
        }
    }

    @Override
    public boolean delete(Path copy) {
        try {
            Files.deleteIfExists(copy);
            return true;
        } catch (IOException e) {
            log.error("Could not delete " + copy, e);
            return false;
        }
    }
}
