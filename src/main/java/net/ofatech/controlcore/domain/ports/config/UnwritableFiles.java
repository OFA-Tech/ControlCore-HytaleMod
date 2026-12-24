package net.ofatech.controlcore.domain.ports.config;

import java.nio.file.Path;
import java.util.List;

/** ControlCore's own files that could not be opened, so changes to them are not kept. */
@FunctionalInterface
public interface UnwritableFiles {

    List<Path> list();
}
