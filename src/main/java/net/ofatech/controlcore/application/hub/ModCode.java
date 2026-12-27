package net.ofatech.controlcore.application.hub;

import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import net.ofatech.controlcore.application.settings.ModNames;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.system.Log;

/** The code a mod gave us, such as a page or a guard, and which parts of it failed the last time they ran. */
public final class ModCode {

    private final String what;
    private final String modId;
    private final ModNames modNames;
    private final Log log;
    private final Set<String> failing = ConcurrentHashMap.newKeySet();

    private volatile boolean stopped;

    public ModCode(String what, String modId, ModNames modNames, Log log) {
        this.what = what;
        this.modId = modId;
        this.modNames = modNames;
        this.log = log;
    }

    /** Runs one part. Empty if it failed or gave nothing; the log says so once, until that part works again. */
    public <T> Optional<T> ask(String part, Supplier<T> code) {
        if (part.equals("onClick")) {
            HubLater.running(this);
        }
        try {
            T answer = Guard.notNull(code.get(), part);
            failing.remove(part);
            return Optional.of(answer);
        } catch (Throwable e) {
            if (part.equals("onClick")) {
                HubLater.handlerFailed();
            }
            // Out of memory and the like is never only a quiet no: it is logged every time.
            if (e instanceof VirtualMachineError | failing.add(part)) {
                // A click carries what the player typed, and the mod's message may quote it.
                log.error(
                        what + " of " + modId + " failed in " + part,
                        part.equals("onClick") ? Failures.withoutText(e) : e);
            }
            Failures.throwIfFatal(e);
            return Optional.empty();
        }
    }

    /** A late answer that failed. */
    void failed(Throwable error) {
        log.error(what + " of " + modId + " failed in onClick", Failures.withoutText(error));
    }

    /** The mod took this registration back. */
    void stop() {
        stopped = true;
    }

    boolean isStopped() {
        return stopped;
    }

    /** Whether a part failed the last time it ran. */
    public boolean isFailing() {
        return !failing.isEmpty();
    }

    Text problem() {
        return Text.key(
                        "controlcore.errors.hub.page_failed",
                        "{mod} has a problem with this page. The server log says more.")
                .with("mod", modNames.of(modId).fallbackText());
    }
}
