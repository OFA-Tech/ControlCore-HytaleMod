package dev.linktest.b;

import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.model.text.Text;

public final class LinkTestB extends JavaPlugin {

    private final AtomicInteger started = new AtomicInteger();

    public LinkTestB(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        BApi.ready = true;
        callOther("setup");
        ControlCoreApi api = ControlCoreApi.get();
        api.clashes().<String>table("linktest:things", Text.of("Link test")).put("OFATechTest:LinkTestB", "LinkTest:Same", 0, "B");
        api.events().subscribe(ServerStarted.class, event -> {
            say("ServerStarted number " + started.incrementAndGet());
            callOther("started");
        });
    }

    private void callOther(String when) {
        try {
            say(when + ": " + CallA.run());
        } catch (LinkageError e) {
            say(when + ": no link, " + e);
        }
    }

    private void say(String text) {
        getLogger().at(Level.INFO).log("%s", "LINKTEST B " + text);
    }
}