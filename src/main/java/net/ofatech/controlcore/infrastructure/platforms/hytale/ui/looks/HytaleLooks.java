package net.ofatech.controlcore.infrastructure.platforms.hytale.ui.looks;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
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

    private static final Set<String> BUILT_IN = Set.of("grimoire", "blood-moon", "azure");
    private final Consumer<Map<String, byte[]>> assets;
    private volatile Consumer<PlayerId> redraw = player -> {};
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
        Map<String, byte[]> files = LookFiles.of(look.folder(), theme.kit(), LookFiles.layouts(look), theme.sprites());
        if (BUILT_IN.contains(theme.id())) {
            OwnKit.art(look, theme.kit()).forEach((name, picture) -> files.put(look.layout(name), picture));
        }
        assets.accept(files);
    }

    /** Run after a player was sent new kits: what is already on their screen keeps the old colours until redrawn. */
    public void onTint(Consumer<PlayerId> redraw) {
        this.redraw = redraw;
    }

    @Override
    public void tint(PlayerId player, Map<String, Map<String, String>> palettes) {
        Map<String, byte[]> files = new HashMap<>();
        palettes.forEach((id, palette) -> {
            Look look = Look.of(id);
            String name = "UI/Custom/" + look.kit();
            byte[] kit = palette.isEmpty()
                    ? LookAssets.read(name)
                    : OwnKit.of(LookFiles.kit(look), palette).getBytes(StandardCharsets.UTF_8);
            if (kit != null) {
                files.put(name, kit);
            }
        });
        if (LookAssets.send(player, files)) {
            redraw.accept(player);
        }
    }

    @Override
    public void follow(Function<PlayerId, String> lookOf) {
        this.lookOf = lookOf;
    }
}
