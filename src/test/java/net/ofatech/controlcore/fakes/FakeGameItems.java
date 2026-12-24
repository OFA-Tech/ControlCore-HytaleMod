package net.ofatech.controlcore.fakes;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.material.MaterialForm;
import net.ofatech.controlcore.domain.ports.game.GameItems;
import net.ofatech.controlcore.infrastructure.platforms.hytale.materials.HytaleMaterialIds;

public final class FakeGameItems implements GameItems {

    public final Set<String> known = new TreeSet<>(HytaleMaterialIds.items().keySet());
    public final Map<String, MaterialForm> marks = new HashMap<>();
    private Function<String, Optional<MaterialForm>> formOf = id -> Optional.empty();

    @Override
    public Map<String, MaterialForm> items() {
        return HytaleMaterialIds.items();
    }

    @Override
    public Map<String, String> liquids() {
        return HytaleMaterialIds.liquids();
    }

    @Override
    public void markWith(Function<String, Optional<MaterialForm>> formOf) {
        this.formOf = formOf;
    }

    /** Loads every item anew, which loses the marks. */
    public void load() {
        marks.clear();
        known.forEach(id -> formOf.apply(id).ifPresent(form -> marks.put(id, form)));
    }
}
