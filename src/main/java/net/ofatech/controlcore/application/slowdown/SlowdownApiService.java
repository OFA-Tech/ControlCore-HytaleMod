package net.ofatech.controlcore.application.slowdown;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.Objects;
import java.util.Optional;
import net.ofatech.controlcore.api.SlowdownApi;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.server.SlowdownStatus;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(SlowdownApi.class)
public final class SlowdownApiService implements SlowdownApi {

    private final SlowdownService slowdown;
    private final Optional<PlayerId> as;

    public SlowdownApiService(SlowdownService slowdown) {
        this(slowdown, Optional.empty());
    }

    private SlowdownApiService(SlowdownService slowdown, Optional<PlayerId> as) {
        this.slowdown = slowdown;
        this.as = as;
    }

    @Override
    public SlowdownApi actingFor(PlayerId player) {
        Objects.requireNonNull(player, "player");
        return new SlowdownApiService(slowdown, Optional.of(player));
    }

    @Override
    public Result<SlowdownStatus> status() {
        return slowdown.status(as);
    }

    @Override
    public Result<Void> restoreNow() {
        return slowdown.restoreNow(as);
    }

    @Override
    public Result<Void> pause(Duration time) {
        return slowdown.pause(as, time);
    }
}
