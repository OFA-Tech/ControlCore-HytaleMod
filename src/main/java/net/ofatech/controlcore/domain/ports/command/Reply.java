package net.ofatech.controlcore.domain.ports.command;

import java.util.Optional;
import java.util.concurrent.CompletionStage;

/** @param later the text of an answer that is not ready yet */
public record Reply(Optional<String> text, Optional<CompletionStage<String>> later) {

    public static Reply of(String text) {
        return new Reply(Optional.of(text), Optional.empty());
    }

    public static Reply none() {
        return new Reply(Optional.empty(), Optional.empty());
    }

    public static Reply later(CompletionStage<String> text) {
        return new Reply(Optional.empty(), Optional.of(text));
    }
}
