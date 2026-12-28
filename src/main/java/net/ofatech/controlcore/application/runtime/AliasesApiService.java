package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import net.ofatech.controlcore.api.AliasesApi;
import net.ofatech.controlcore.application.aliases.AliasService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(AliasesApi.class)
public final class AliasesApiService implements AliasesApi {

    private final AliasService aliases;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public AliasesApiService(AliasService aliases, PlayerDirectory directory) {
        this(aliases, directory, ApiActor.MOD);
    }

    private AliasesApiService(AliasService aliases, PlayerDirectory directory, ApiActor actor) {
        this.aliases = aliases;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public AliasesApi actingFor(PlayerId player) {
        return new AliasesApiService(aliases, directory, ApiActor.of(player, directory));
    }

    @Override
    public List<Alias> list() {
        return aliases.list(actor.who()).stream()
                .map(alias ->
                        new Alias(alias.name(), alias.command(), alias.by(), alias.at(), aliases.working(alias.name())))
                .toList();
    }

    @Override
    public Result<Void> add(String name, String command) {
        return actor.run(() -> aliases.add(name, command, actor.who()));
    }

    @Override
    public Result<Void> remove(String name) {
        return actor.run(() -> aliases.remove(name, actor.who()));
    }
}
