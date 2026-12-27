package net.ofatech.controlcore.application.hub;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.players.CommandChecks;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.event.ShortcutsChanged;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.config.ShortcutFile;
import net.ofatech.controlcore.domain.ports.event.EventPublisher;
import net.ofatech.controlcore.domain.ports.game.CommandRunner;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** The admins' command buttons. Events are sent outside the lock, because a listener may change them again. */
public final class ShortcutService {

    private static final String SEPARATOR = "\u001f";

    private final SavesService saves;
    private final ShortcutFile file;
    private final SettingPermissionPolicy policy;
    private final CommandRunner commands;
    private final CommandChecks checks;
    private final ChangeRecorder history;
    private final EventPublisher publisher;
    private final Log log;

    private List<Shortcut> shortcuts;
    private boolean unreadable;

    public ShortcutService(
            SavesService saves,
            ShortcutFile file,
            SettingPermissionPolicy policy,
            CommandRunner commands,
            CommandChecks checks,
            ChangeRecorder history,
            EventPublisher publisher,
            Log log) {
        this.checks = checks;
        this.saves = saves;
        this.file = file;
        this.policy = policy;
        this.commands = commands;
        this.history = history;
        this.publisher = publisher;
        this.log = log;
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public List<Shortcut> list(Optional<PlayerId> who) {
        return mayManage(who) ? all() : List.of();
    }

    public Optional<Shortcut> find(String name, Optional<PlayerId> who) {
        return list(who).stream().filter(shortcut -> named(shortcut, name)).findFirst();
    }

    public Result<Void> add(Shortcut shortcut, Optional<PlayerId> who) {
        Guard.notNull(shortcut, "shortcut");
        return change(who, now -> {
            if (place(now, shortcut.name()) >= 0) {
                return exists(shortcut.name());
            }
            now.add(shortcut);
            return Result.success(new Change(shortcut.name(), "", encode(shortcut)));
        });
    }

    public Result<Void> edit(String name, Shortcut shortcut, Optional<PlayerId> who) {
        Guard.notNull(shortcut, "shortcut");
        return change(who, now -> {
            int place = place(now, name);
            if (place < 0) {
                return unknown(name);
            }
            int taken = place(now, shortcut.name());
            if (taken >= 0 && taken != place) {
                return exists(shortcut.name());
            }
            Shortcut before = now.set(place, shortcut);
            return Result.success(new Change(before.name(), encode(before), encode(shortcut)));
        });
    }

    public Result<Void> remove(String name, Optional<PlayerId> who) {
        return change(who, now -> {
            int place = place(now, name);
            if (place < 0) {
                return unknown(name);
            }
            Shortcut before = now.remove(place);
            return Result.success(new Change(before.name(), encode(before), ""));
        });
    }

    public Result<Void> run(PlayerId player, String name) {
        Optional<PlayerId> who = Optional.of(player);
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        Optional<Shortcut> shortcut = find(name, who);
        if (shortcut.isEmpty()) {
            return unknown(name);
        }
        return runAs(player, shortcut.get().command());
    }

    /** Only admins reach here and an admin is never stopped; the check keeps it so if shortcuts ever open to others. */
    private Result<Void> runAs(PlayerId player, String command) {
        if (!checks.mayRunFromControl(player, command)) {
            return Result.failure(forbidden());
        }
        commands.runAs(player, command);
        return Result.success();
    }

    /** Runs the shortcut as it was drawn, and not another command that took its name since. */
    Result<Void> run(PlayerId player, Shortcut drawn) {
        Optional<PlayerId> who = Optional.of(player);
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        if (!list(who).contains(drawn)) {
            return HomePage.gone();
        }
        return runAs(player, drawn.command());
    }

    /** Undoes one entry of History, which has the whole shortcut before and after. */
    public Result<Void> rollback(String before, String after, Optional<PlayerId> who) {
        Optional<Shortcut> old = decode(before);
        Optional<Shortcut> now = decode(after);
        if (old.isEmpty()) {
            return remove(now.map(Shortcut::name).orElse(""), who);
        }
        return now.isEmpty() ? add(old.get(), who) : edit(now.get().name(), old.get(), who);
    }

    public String shown(String value, Translator tr) {
        return decode(value)
                .map(shortcut -> describe(shortcut, tr))
                .orElseGet(() -> tr.t("controlcore.history.value.none"));
    }

    String describe(Shortcut shortcut, Translator tr) {
        return shortcut.name() + ": /" + shortcut.command()
                + (shortcut.confirm() ? " " + tr.t("controlcore.hub.shortcut.asks") : "");
    }

    private record Change(String target, String before, String after) {}

    private Result<Void> change(Optional<PlayerId> who, Function<List<Shortcut>, Result<Change>> edit) {
        return HeldChanges.during(() -> changeNow(who, edit));
    }

    private Result<Void> changeNow(Optional<PlayerId> who, Function<List<Shortcut>, Result<Change>> edit) {
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        List<Shortcut> next;
        synchronized (this) {
            next = new ArrayList<>(all());
            if (unreadable) {
                return Result.failure(Error.unavailable(
                        "Hub.ShortcutsUnreadable",
                        Text.key(
                                        "controlcore.errors.hub.shortcuts_unreadable",
                                        "{file} has a mistake in it, so shortcuts can't be changed. Fix or delete it and restart.")
                                .with("file", file.path().getFileName().toString())));
            }
            Result<Change> changed = edit.apply(next);
            if (changed.isFailure()) {
                return Result.failure(changed.error());
            }
            Result<Void> saved = save().write(file.write(next));
            if (saved.isFailure()) {
                return saved;
            }
            shortcuts = List.copyOf(next);
            Change done = changed.value();
            history.record(Kind.SHORTCUT, done.target(), done.before(), done.after(), false);
        }
        publisher.publish(new ShortcutsChanged(next));
        return Result.success();
    }

    private synchronized List<Shortcut> all() {
        if (shortcuts == null) {
            try {
                shortcuts = save().read().map(file::read).orElse(List.of());
            } catch (RuntimeException e) {
                log.error(
                        "Could not understand " + file.path() + ", so there are no shortcuts ("
                                + e.getClass().getSimpleName() + ")",
                        null);
                shortcuts = List.of();
                unreadable = true;
            }
        }
        return shortcuts;
    }

    private Save save() {
        return saves.file("controlcore", file.path(), SaveFormat.version(1));
    }

    private static boolean named(Shortcut shortcut, String name) {
        return shortcut.name().equalsIgnoreCase(name.strip());
    }

    private static int place(List<Shortcut> shortcuts, String name) {
        for (int place = 0; place < shortcuts.size(); place++) {
            if (named(shortcuts.get(place), name)) {
                return place;
            }
        }
        return -1;
    }

    private static String encode(Shortcut shortcut) {
        return shortcut.name() + SEPARATOR + shortcut.command() + SEPARATOR + shortcut.confirm();
    }

    private static Optional<Shortcut> decode(String value) {
        String[] parts = value.split(SEPARATOR, -1);
        return parts.length == 3
                ? Optional.of(new Shortcut(parts[0], parts[1], Boolean.parseBoolean(parts[2])))
                : Optional.empty();
    }

    /** A shortcut from what someone typed in a command, where Hytale leaves the quotes around a text. */
    static Result<Shortcut> typed(String name, String command, boolean confirm) {
        String plain = unquoted(name);
        if (plain.isBlank() || KeyAction.normalizeCommand(command).isBlank()) {
            return Result.failure(Error.validation(
                    "Hub.ShortcutEmpty",
                    Text.key("controlcore.errors.hub.shortcut_empty", "Write a name and a command.")));
        }
        return Result.success(new Shortcut(plain, command, confirm));
    }

    static String unquoted(String typed) {
        String text = typed.strip();
        boolean quoted = text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"");
        return quoted ? text.substring(1, text.length() - 1).strip() : text;
    }

    static Error forbidden() {
        return Error.forbidden(
                "Hub.ShortcutsForbidden",
                Text.key("controlcore.errors.hub.shortcuts_forbidden", "Only admins can use shortcuts."));
    }

    private static <T> Result<T> exists(String name) {
        return Result.failure(Error.conflict(
                "Hub.ShortcutExists",
                Text.key("controlcore.errors.hub.shortcut_exists", "There is already a shortcut named {name}.")
                        .with("name", name)));
    }

    static <T> Result<T> unknown(String name) {
        return Result.failure(Error.notFound(
                "Hub.UnknownShortcut",
                Text.key("controlcore.errors.hub.unknown_shortcut", "There is no shortcut named {name}.")
                        .with("name", name)));
    }
}
