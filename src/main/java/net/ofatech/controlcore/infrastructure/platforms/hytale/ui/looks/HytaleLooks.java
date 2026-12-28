package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.hub.Theme;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.capability.LookRegistrar;

/** Sends looks to Hytale and knows which one each player sees. */
public final class HytaleLooks implements LookRegistrar {

    private static final Pattern DEFINED = Pattern.compile("(?m)^@(\\w+) = ");

    private final Consumer<Map<String, byte[]>> assets;
    private volatile Function<PlayerId, String> lookOf = player -> "slate";

    public HytaleLooks(Consumer<Map<String, byte[]>> assets) {
        this.assets = assets;
    }

    public Look of(PlayerId player) {
        return Look.of(lookOf.apply(player));
    }

    @Override
    public Set<String> kitNames() {
        return DEFINED.matcher(LookFiles.kit(Look.SLATE))
                .results()
                .map(name -> name.group(1))
                .collect(Collectors.toUnmodifiableSet());
    }

    @Override
    public Theme load(String id, Text name) {
        Look look = Look.of(id);
        String kit = LookFiles.kit(look);
        return Theme.of(id, name, kit, LookFiles.sprites(look, kit));
    }

    @Override
    public void add(Theme theme) {
        Look look = Look.of(theme.id());
        assets.accept(LookFiles.of(look.folder(), theme.kit(), LookFiles.layouts(look), theme.sprites()));
    }

    @Override
    public void follow(Function<PlayerId, String> lookOf) {
        this.lookOf = lookOf;
    }
}
