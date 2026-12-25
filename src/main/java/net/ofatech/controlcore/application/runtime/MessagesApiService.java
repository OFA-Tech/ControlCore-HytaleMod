package net.ofatech.controlcore.application.runtime;

import com.google.auto.service.AutoService;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.MessagesApi;
import net.ofatech.controlcore.application.players.MessageService;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.result.Result;

@AutoService(MessagesApi.class)
public final class MessagesApiService implements MessagesApi {

    private final MessageService messages;
    private final Optional<PlayerId> as;

    public MessagesApiService(MessageService messages) {
        this(messages, Optional.empty());
    }

    private MessagesApiService(MessageService messages, Optional<PlayerId> as) {
        this.messages = messages;
        this.as = as;
    }

    @Override
    public MessagesApi actingFor(PlayerId player) {
        Objects.requireNonNull(player, "player");
        return new MessagesApiService(messages, Optional.of(player));
    }

    @Override
    public Result<Void> send(PlayerId from, PlayerId to, String text) {
        return own(from, () -> messages.send(from, to, text));
    }

    @Override
    public Result<Void> ignore(PlayerId player, PlayerId other) {
        return own(player, () -> messages.ignore(player, other));
    }

    @Override
    public Result<Void> unignore(PlayerId player, PlayerId other) {
        return own(player, () -> messages.unignore(player, other));
    }

    @Override
    public List<PlayerId> ignored(PlayerId player) {
        return self(player) ? messages.ignored(player) : List.of();
    }

    private boolean self(PlayerId player) {
        return as.isEmpty() || as.get().equals(player);
    }

    private Result<Void> own(PlayerId player, Supplier<Result<PlayerId>> work) {
        if (!self(player)) {
            return MessageService.failure("NotYours");
        }
        Result<PlayerId> done = work.get();
        return done.isSuccess() ? Result.success(null) : Result.failure(done.error());
    }
}
