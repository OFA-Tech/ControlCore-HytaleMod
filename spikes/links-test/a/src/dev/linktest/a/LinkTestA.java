package dev.linktest.a;

import com.hypixel.hytale.server.core.HytaleServer;
import com.hypixel.hytale.server.core.plugin.JavaPlugin;
import com.hypixel.hytale.server.core.plugin.JavaPluginInit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.event.ServerStarted;
import net.ofatech.controlcore.domain.model.text.Text;

public final class LinkTestA extends JavaPlugin {

    private final AtomicInteger started = new AtomicInteger();

    public LinkTestA(JavaPluginInit init) {
        super(init);
    }

    @Override
    protected void setup() {
        AApi.ready = true;
        callOther("setup");
        ControlCoreApi api = ControlCoreApi.get();
        api.clashes().<String>table("linktest:things", Text.of("Link test")).put("OFATechTest:LinkTestA", "linktest:same", 0, "A");
        damagedSave();
        api.events().subscribe(ServerStarted.class, event -> {
            say("ServerStarted number " + started.incrementAndGet());
            callOther("started");
            stopSoon();
        });
    }

    private void callOther(String when) {
        try {
            say(when + ": " + CallB.run());
        } catch (LinkageError e) {
            say(when + ": no link, " + e);
        }
    }

    private void damagedSave() {
        try {
            Path file = getDataDirectory().resolve("damaged.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "{ this is not json");
            Save save = ControlCoreApi.get().saves().file("OFATechTest:LinkTestA", file, SaveFormat.version(1));
            say("damaged save state=" + save.state());
        } catch (IOException e) {
            say("damaged save could not be prepared: " + e);
        }
    }

    private void stopSoon() {
        Thread.ofPlatform().daemon().start(() -> {
            try {
                Thread.sleep(20_000);
            } catch (InterruptedException e) {
                return;
            }
            say("ServerStarted count=" + started.get());
            HytaleServer.get().shutdownServer();
        });
    }

    private void say(String text) {
        getLogger().at(Level.INFO).log("%s", "LINKTEST A " + text);
    }
}