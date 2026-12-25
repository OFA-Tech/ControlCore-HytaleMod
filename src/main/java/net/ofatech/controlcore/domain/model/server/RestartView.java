package net.ofatech.controlcore.domain.model.server;

import net.ofatech.controlcore.domain.event.Subscription;
import net.ofatech.controlcore.domain.result.Result;

public interface RestartView {

    boolean counting();

    String status();

    Result<String> restart(String delay, String reason);

    Result<String> cancel();

    Subscription onChange(Runnable listener);
}
