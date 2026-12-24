package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.api.FrequenciesApi;
import net.ofatech.controlcore.application.frequencies.FrequencyService;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.frequency.Frequency;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(FrequenciesApi.class)
public final class FrequenciesApiService implements FrequenciesApi {

    private final FrequencyService frequencies;
    private final PlayerDirectory directory;
    private final ApiActor actor;

    public FrequenciesApiService(FrequencyService frequencies, PlayerDirectory directory) {
        this(frequencies, directory, ApiActor.MOD);
    }

    private FrequenciesApiService(FrequencyService frequencies, PlayerDirectory directory, ApiActor actor) {
        this.frequencies = frequencies;
        this.directory = directory;
        this.actor = actor;
    }

    @Override
    public FrequenciesApi actingFor(PlayerId player) {
        return new FrequenciesApiService(frequencies, directory, ApiActor.of(player, directory));
    }

    @Override
    public List<Frequency> all() {
        return frequencies.all(actor.who());
    }

    @Override
    public List<Frequency> visibleTo(PlayerId player) {
        return frequencies.visibleTo(player, actor.who());
    }

    @Override
    public Optional<Frequency> find(String id) {
        return frequencies.find(id, actor.who());
    }

    @Override
    public boolean mayUse(PlayerId player, String id) {
        return frequencies.mayUse(player, id, actor.who());
    }

    @Override
    public Result<Frequency> create(PlayerId owner, String name, boolean isPublic) {
        return actor.run(() -> frequencies.create(owner, name, isPublic, actor.who()));
    }

    @Override
    public Result<Frequency> rename(String id, String name) {
        return actor.run(() -> frequencies.rename(id, name, actor.who()));
    }

    @Override
    public Result<Frequency> setPublic(String id, boolean isPublic) {
        return actor.run(() -> frequencies.setPublic(id, isPublic, actor.who()));
    }

    @Override
    public Result<Void> delete(String id) {
        return actor.run(() -> frequencies.delete(id, actor.who()));
    }
}
