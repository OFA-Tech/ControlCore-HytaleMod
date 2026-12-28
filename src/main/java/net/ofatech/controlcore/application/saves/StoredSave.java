package net.ofatech.controlcore.application.saves;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.UnaryOperator;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.ports.config.SaveFiles.Stored;
import net.ofatech.controlcore.domain.ports.config.SaveText;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

final class StoredSave implements Save {

    static final Text UNREADABLE_REASON = Text.key(
            "controlcore.saves.reason.unreadable", "It could not be opened. Fix the file and restart the server.");

    static Text newerReason(int found, int current) {
        return Text.key(
                        "controlcore.saves.reason.newer",
                        "Made by a newer version of the mod (save version {found}, this mod reads up to {current}).")
                .with("found", found, "current", current);
    }

    private final String label;
    private final SaveSlot slot;
    private final SaveFormat format;
    private final SaveText saveText;
    private final Log log;
    private final Set<String> told;
    private final List<String> damaged = new CopyOnWriteArrayList<>();

    private State state;
    private Text reason = Text.of("");
    private String protectedText;
    private boolean lastWriteFailed;

    StoredSave(String label, SaveSlot slot, SaveFormat format, SaveText saveText, Log log, Set<String> told) {
        this.label = label;
        this.slot = slot;
        this.format = format;
        this.saveText = saveText;
        this.log = log;
        this.told = told;
    }

    int version() {
        return format.current();
    }

    @Override
    public synchronized Optional<String> read() {
        if (state == State.UNREADABLE) {
            return Optional.empty();
        }
        return switch (slot.read()) {
            case Stored.Missing missing -> {
                state = state == State.DAMAGED ? State.DAMAGED : State.EMPTY;
                yield Optional.empty();
            }
            case Stored.Content content -> open(content.text());
            case Stored.Damaged damaged -> setAside();
            case Stored.Unopened unopened -> unreadable();
        };
    }

    @Override
    public synchronized Result<Void> write(String json) {
        String wrapped = saveText.wrap(format.current(), json);
        // The wrapper adds a level, so JSON at the reader's depth limit would be written but never read again.
        if (!saveText.isJson(json) || !saveText.isJson(wrapped)) {
            notWritten("the new content is not JSON that can be read back");
            return Result.failure(Error.validation(
                    "Saves.NotJson", Text.key("controlcore.errors.saves.not_json", "Only JSON can be saved.")));
        }
        if (state == null) {
            read();
        }
        if (isProtected()) {
            return refused();
        }
        lastWriteFailed = !slot.write(wrapped);
        if (lastWriteFailed) {
            return failed();
        }
        state = state == State.UPGRADED ? State.UPGRADED : State.CURRENT;
        return Result.success();
    }

    @Override
    public synchronized void notMade() {
        notWritten("its mod could not turn the new content into text");
    }

    private void notWritten(String why) {
        if (state == null) {
            read();
        }
        if (isProtected()) {
            return;
        }
        if (!lastWriteFailed) {
            log.warn(label + " was not written: " + why + ".");
        }
        lastWriteFailed = true;
        slot.notMade();
    }

    synchronized boolean lastWriteFailed() {
        return lastWriteFailed;
    }

    @Override
    public synchronized Result<Void> flush() {
        if (state == null) {
            read();
        }
        if (isProtected()) {
            return refused();
        }
        return lastWriteFailed || !slot.flush() ? failed() : Result.success();
    }

    private static Result<Void> refused() {
        return Result.failure(Error.unavailable(
                "Saves.Protected",
                Text.key(
                        "controlcore.errors.saves.protected",
                        "This save is protected, so nothing new is being kept. An admin can see why on the Health"
                                + " page.")));
    }

    private static Result<Void> failed() {
        return Result.failure(Error.failure(
                "Saves.Failed",
                Text.key("controlcore.errors.saves.failed", "Could not save. The server log says why.")));
    }

    @Override
    public synchronized State state() {
        if (state == null) {
            read();
        }
        return state;
    }

    synchronized Optional<Problem> problem() {
        return isProtected() ? Optional.of(new Problem(state, reason)) : Optional.empty();
    }

    record Problem(State state, Text reason) {}

    /** Where every damaged one found since the server started was kept, also after new saves. */
    List<String> damaged() {
        return damaged;
    }

    /** Whether writes are refused. A newer or failed save that somebody took away protects nothing any more. */
    synchronized boolean isProtected() {
        if (state == State.UNREADABLE) {
            return true;
        }
        if (state != State.NEWER && state != State.UPGRADE_FAILED) {
            return false;
        }
        if (slot.read() instanceof Stored.Missing) {
            state = State.EMPTY;
            protectedText = null;
            return false;
        }
        return true;
    }

    private Optional<String> open(String text) {
        if (text.equals(protectedText)) {
            return Optional.empty();
        }
        protectedText = null;
        Optional<SaveText.Found> read = saveText.read(text);
        if (read.isEmpty()) {
            return setAside();
        }
        SaveText.Found found = read.get();
        if (found.version() > format.current()) {
            warn("was made by a newer version of the mod: it has version " + found.version() + ", this mod reads up to "
                    + format.current() + ". It is left untouched and nothing is saved over it");
            return protect(State.NEWER, text, newerReason(found.version(), format.current()));
        }
        if (found.version() == format.current()) {
            state = state == State.UPGRADED ? State.UPGRADED : State.CURRENT;
            return Optional.of(found.body());
        }
        return upgrade(found, text);
    }

    private Optional<String> upgrade(SaveText.Found found, String text) {
        String body = found.body();
        for (int from = found.version(); from < format.current(); from++) {
            Optional<UnaryOperator<String>> step = format.step(from);
            if (step.isEmpty()) {
                warn("has no version number and the mod has no step for that. It is left untouched and nothing is"
                        + " saved over it");
                return protect(
                        State.UPGRADE_FAILED,
                        text,
                        Text.key(
                                "controlcore.saves.reason.no_version",
                                "It has no version number, and the mod does not say how to read it."));
            }
            try {
                body = step.get().apply(body);
            } catch (Throwable e) {
                Failures.throwIfFatal(e);
                return stepFailed(from, text, e);
            }
            if (!saveText.isJson(body)) {
                return stepFailed(from, text, new IllegalStateException("the step did not return JSON"));
            }
        }
        if (!slot.copy(found.version())) {
            warn("was not upgraded because its copy could not be made. It is left untouched");
            return protect(
                    State.UPGRADE_FAILED,
                    text,
                    Text.key("controlcore.saves.reason.copy_failed", "The copy before the upgrade could not be made."));
        }
        if (!slot.write(saveText.wrap(format.current(), body))) {
            warn("was not upgraded because the result could not be written. It is left untouched");
            return protect(
                    State.UPGRADE_FAILED,
                    text,
                    Text.key("controlcore.saves.reason.write_failed", "The upgraded save could not be written."));
        }
        if (told.add(label + State.UPGRADED + found.version())) {
            log.info(label + " was upgraded from version " + found.version() + " to " + format.current()
                    + "; a copy of the old one was kept");
        }
        state = State.UPGRADED;
        return Optional.of(body);
    }

    private Optional<String> stepFailed(int from, String text, Throwable cause) {
        if (told.add(label + State.UPGRADE_FAILED + from)) {
            log.error(
                    label + " could not be upgraded: the step from version " + from
                            + " failed. It is left untouched and" + " nothing is saved over it",
                    cause);
        }
        return protect(
                State.UPGRADE_FAILED,
                text,
                Text.key("controlcore.saves.reason.step_failed", "The upgrade from save version {from} failed.")
                        .with("from", from));
    }

    private Optional<String> setAside() {
        Optional<String> kept = slot.moveAside();
        if (kept.isEmpty()) {
            return unreadable();
        }
        warn("was damaged. It was kept as " + kept.get() + " and the save starts empty");
        damaged.add(kept.get());
        state = State.DAMAGED;
        return Optional.empty();
    }

    private Optional<String> unreadable() {
        warn("could not be opened. It is left untouched and nothing is saved until the server restarts");
        return protect(State.UNREADABLE, null, UNREADABLE_REASON);
    }

    private Optional<String> protect(State why, String text, Text because) {
        state = why;
        protectedText = text;
        reason = because;
        return Optional.empty();
    }

    private void warn(String what) {
        if (told.add(label + what)) {
            log.warn(label + " " + what + ".");
        }
    }
}
