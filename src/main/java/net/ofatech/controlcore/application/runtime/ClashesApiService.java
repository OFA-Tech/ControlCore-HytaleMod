package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import net.ofatech.controlcore.api.AddonTable;
import net.ofatech.controlcore.api.Clash;
import net.ofatech.controlcore.api.ClashesApi;
import net.ofatech.controlcore.application.clashes.ClashesService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.text.Text;

@AutoService(ClashesApi.class)
public final class ClashesApiService implements ClashesApi {

    private final ClashesService clashes;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public ClashesApiService(ClashesService clashes, PlayerDirectory directory) {
        this(clashes, directory, ApiActor.MOD);
    }

    private ClashesApiService(ClashesService clashes, PlayerDirectory directory, ApiActor actor) {
        this.clashes = clashes;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public ClashesApi actingFor(PlayerId player) {
        return new ClashesApiService(clashes, directory, ApiActor.of(player, directory));
    }

    @Override
    public <T> AddonTable<T> table(String id, Text name) {
        return clashes.table(id, name);
    }

    @Override
    public List<Clash> list() {
        return clashes.list(actor.who());
    }
}
