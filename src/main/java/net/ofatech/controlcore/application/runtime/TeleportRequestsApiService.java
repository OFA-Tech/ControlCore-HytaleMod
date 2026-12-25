package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.TeleportGuard;
import net.ofatech.controlcore.api.TeleportRequestsApi;
import net.ofatech.controlcore.application.players.TeleportRequestService;
import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(TeleportRequestsApi.class)
public final class TeleportRequestsApiService implements TeleportRequestsApi {

    private final TeleportRequestService requests;
    private final Optional<PlayerId> as;

    public TeleportRequestsApiService(TeleportRequestService requests) {
        this(requests, Optional.empty());
    }

    private TeleportRequestsApiService(TeleportRequestService requests, Optional<PlayerId> as) {
        this.requests = requests;
        this.as = as;
    }

    @Override
    public TeleportRequestsApi actingFor(PlayerId player) {
        Objects.requireNonNull(player, "player");
        return new TeleportRequestsApiService(requests, Optional.of(player));
    }

    @Override
    public Result<Void> ask(PlayerId from, PlayerId to, boolean here) {
        return own(from, () -> requests.ask(from, to, here));
    }

    @Override
    public Result<Void> accept(PlayerId player, PlayerId from) {
        return own(player, () -> requests.accept(player, from));
    }

    @Override
    public Result<Void> deny(PlayerId player, PlayerId from) {
        return own(player, () -> requests.deny(player, from));
    }

    @Override
    public Result<Void> cancel(PlayerId player) {
        return own(player, () -> requests.cancel(player));
    }

    @Override
    public List<Request> open(PlayerId player) {
        return self(player) ? requests.open(player) : List.of();
    }

    @Override
    public Subscription guard(String modId, TeleportGuard guard) {
        if (as.isPresent()) {
            throw new UnsupportedOperationException("A guard is a mod's own rule: register it without actingFor");
        }
        return requests.guard(modId, guard);
    }

    private boolean self(PlayerId player) {
        return as.isEmpty() || as.get().equals(player);
    }

    private Result<Void> own(PlayerId player, Supplier<Result<PlayerId>> work) {
        if (!self(player)) {
            return TeleportRequestService.failure("NotYours");
        }
        Result<PlayerId> done = work.get();
        return done.isSuccess() ? Result.success(null) : Result.failure(done.error());
    }
}
