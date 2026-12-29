package net.ofatech.controlcore.fakes;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.LookRegistrar;

public final class FakeLookRegistrar implements LookRegistrar {

    public final List<Theme> added = new ArrayList<>();
    public Function<PlayerId, String> lookOf;
    public final List<Map<String, Map<String, String>>> tints = new ArrayList<>();

    @Override
    public void tint(PlayerId player, Map<String, Map<String, String>> palettes) {
        tints.add(palettes);
    }

    @Override
    public Set<String> kitNames() {
        return Set.of("Ink", "Panel");
    }

    @Override
    public Theme load(String id, Text name) {
        return Theme.of(
                id,
                name,
                "@Ink = #ffffff; // on: Panel\n@Accent = #ffffff; // on: Panel\n@Panel = #000000;\n",
                Map.of());
    }

    @Override
    public void add(Theme theme) {
        added.add(theme);
    }

    @Override
    public void follow(Function<PlayerId, String> lookOf) {
        this.lookOf = lookOf;
    }
}
