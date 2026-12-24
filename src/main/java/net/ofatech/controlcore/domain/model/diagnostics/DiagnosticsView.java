package net.ofatech.controlcore.domain.model.diagnostics;

import java.util.List;
import net.ofatech.controlcore.domain.result.Result;

public interface DiagnosticsView {

    /** {@code copyId} names a save copy the viewer can delete from this line, or is empty. */
    record Line(String label, String value, boolean warning, String copyId) {

        public Line(String label, String value, boolean warning) {
            this(label, value, warning, "");
        }
    }

    record Section(String title, List<Line> lines) {}

    List<Section> sections();

    Result<String> writeReport();

    Result<String> deleteCopy(String id);
}
