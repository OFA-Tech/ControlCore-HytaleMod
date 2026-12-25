package net.ofatech.controlcore.domain.model.server;

import net.ofatech.controlcore.domain.result.Result;

public interface MaintenanceView {

    boolean on();

    String status();

    String message();

    String motd();

    Result<String> turnOn(String message, String motd, String offAfter);

    Result<String> turnOff();
}
