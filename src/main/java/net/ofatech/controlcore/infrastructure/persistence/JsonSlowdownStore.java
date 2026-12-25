package net.ofatech.controlcore.infrastructure.persistence;

import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.server.SlowdownState;
import net.ofatech.controlcore.domain.ports.config.OwnFiles;
import net.ofatech.controlcore.domain.ports.config.SlowdownStore;
import net.ofatech.controlcore.domain.ports.system.Log;

public final class JsonSlowdownStore implements SlowdownStore, OwnFile {

    private final JsonFile file;

    public JsonSlowdownStore(Path file, Log log) {
        this.file = new JsonFile(file, log, "what slowdown protection lowered");
    }

    @Override
    public Optional<OwnFiles.Problem> problem() {
        return file.problem();
    }

    @Override
    public boolean usable() {
        return file.problem().isEmpty();
    }

    @Override
    public synchronized SlowdownState load() {
        return file.<FileForm>read(FileForm.class)
                .map(form -> new SlowdownState(form.viewOld, form.viewSet, form.viewLowest, form.spawningOff))
                .orElse(SlowdownState.NONE);
    }

    @Override
    public synchronized boolean save(SlowdownState state) {
        FileForm form = new FileForm();
        form.viewOld = state.viewOld();
        form.viewSet = state.viewSet();
        form.viewLowest = state.viewLowest();
        form.spawningOff = state.spawningOff();
        return file.write(form, FileForm.class);
    }

    private static final class FileForm {
        private int viewOld;
        private int viewSet;
        private int viewLowest;
        private List<String> spawningOff;
    }
}
