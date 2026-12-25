package net.ofatech.controlcore.domain.model.diagnostics;

import java.util.List;
import net.ofatech.controlcore.domain.result.Result;

public interface DiagnosticsView {

    /**
     * {@code copyId} names a save copy the viewer can delete from this line, or is empty. {@code action} with its
     * {@code button} label puts a button on the line, run by {@link #act}.
     */
    record Line(String label, String value, boolean warning, String copyId, String action, String button) {
        public Line(String label, String value, boolean warning) {
            this(label, value, warning, "");
        }

        public Line(String label, String value, boolean warning, String copyId) {
            this(label, value, warning, copyId, "", "");
        }
    }

    record Section(String title, List<Line> lines) {}

    List<Section> sections();

    Result<String> writeReport();

    Result<String> deleteCopy(String id);

    Result<String> act(String action);
}
