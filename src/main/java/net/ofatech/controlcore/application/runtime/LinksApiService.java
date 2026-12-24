package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.api.Answers;
import net.ofatech.controlcore.api.Link;
import net.ofatech.controlcore.api.LinkStatus;
import net.ofatech.controlcore.api.LinksApi;
import net.ofatech.controlcore.application.links.LinksService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;

@AutoService(LinksApi.class)
public final class LinksApiService implements LinksApi {

    private final LinksService links;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public LinksApiService(LinksService links, PlayerDirectory directory) {
        this(links, directory, ApiActor.MOD);
    }

    private LinksApiService(LinksService links, PlayerDirectory directory, ApiActor actor) {
        this.links = links;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public LinksApi actingFor(PlayerId player) {
        return new LinksApiService(links, directory, ApiActor.of(player, directory));
    }

    @Override
    public Subscription register(Link link) {
        return links.register(link);
    }

    @Override
    public List<LinkStatus> list() {
        return links.list(actor.who());
    }

    @Override
    public <S, R> Optional<R> askFirst(Class<S> service, Function<? super S, ? extends R> question) {
        return links.askFirst(service, question);
    }

    @Override
    public <S, R> Answers<R> askAll(Class<S> service, Function<? super S, ? extends R> question) {
        return links.askAll(service, question);
    }
}
