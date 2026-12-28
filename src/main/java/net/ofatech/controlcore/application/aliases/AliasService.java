package net.ofatech.controlcore.application.aliases;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import net.ofatech.controlcore.api.Save;
import net.ofatech.controlcore.api.SaveFormat;
import net.ofatech.controlcore.application.history.ChangeRecorder;
import net.ofatech.controlcore.application.history.HeldChanges;
import net.ofatech.controlcore.application.players.CommandChecks;
import net.ofatech.controlcore.application.saves.SavesService;
import net.ofatech.controlcore.application.settings.SettingPermissionPolicy;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.aliases.Alias;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Kind;
import net.ofatech.controlcore.domain.model.keys.KeyAction;
import net.ofatech.controlcore.domain.model.text.Text;
import net.ofatech.controlcore.domain.model.text.Translator;
import net.ofatech.controlcore.domain.ports.command.AliasRegistrar;
import net.ofatech.controlcore.domain.ports.config.AliasFile;
import net.ofatech.controlcore.domain.ports.game.CommandPaths;
import net.ofatech.controlcore.domain.ports.system.Clock;
import net.ofatech.controlcore.domain.ports.system.Log;
import net.ofatech.controlcore.domain.result.Error;
import net.ofatech.controlcore.domain.result.Result;

/** The admins' command aliases: what is saved, and which of them the game has a command for right now. */
public final class AliasService {

    private static final Pattern NAME = Pattern.compile("[a-z0-9-]{1,32}");

    private final SavesService saves;
    private final AliasFile file;
    private final AliasRegistrar registrar;
    private final CommandPaths paths;
    private final CommandChecks checks;
    private final SettingPermissionPolicy policy;
    private final AliasSettings settings;
    private final ChangeRecorder history;
    private final Clock clock;
    private final Log log;

    private final Map<String, Runnable> registered = new HashMap<>();
    private List<Alias> aliases;
    private boolean unreadable;

    public AliasService(
            SavesService saves,
            AliasFile file,
            AliasRegistrar registrar,
            CommandPaths paths,
            CommandChecks checks,
            SettingPermissionPolicy policy,
            AliasSettings settings,
            ChangeRecorder history,
            Clock clock,
            Log log) {
        this.saves = saves;
        this.file = file;
        this.registrar = registrar;
        this.paths = paths;
        this.checks = checks;
        this.policy = policy;
        this.settings = settings;
        this.history = history;
        this.clock = clock;
        this.log = log;
    }

    public boolean mayManage(Optional<PlayerId> who) {
        return who.isEmpty() || policy.isAdmin(who.get());
    }

    public synchronized List<Alias> list(Optional<PlayerId> who) {
        return mayManage(who) ? all() : List.of();
    }

    /** Whether the game has this alias now; false while its command is missing or the name is taken. */
    public synchronized boolean working(String name) {
        return registered.containsKey(name);
    }

    /** Registers what can work and takes away what no longer has its command. Every mod is loaded by then. */
    public synchronized void sync() {
        for (Alias alias : all()) {
            boolean runs = paths.resolve(alias.command()).isPresent();
            boolean on = registered.containsKey(alias.name());
            if (on && !runs) {
                registered.remove(alias.name()).run();
            } else if (!on && runs && paths.resolve(alias.name()).isEmpty()) {
                try {
                    register(alias);
                } catch (RuntimeException e) {
                    log.error("Could not add the command alias /" + alias.name(), e);
                }
            }
        }
    }

    public Result<Void> add(String name, String command, Optional<PlayerId> who) {
        return HeldChanges.during(() -> addNow(name, command, who));
    }

    private synchronized Result<Void> addNow(String typedName, String typedCommand, Optional<PlayerId> who) {
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        String name = plain(typedName);
        String command = KeyAction.normalizeCommand(unquoted(typedCommand));
        List<Alias> now = all();
        if (unreadable) {
            return Result.failure(unreadableError());
        }
        if (!NAME.matcher(name).matches()) {
            return Result.failure(Error.validation(
                    "Aliases.BadName",
                    Text.key(
                            "controlcore.errors.aliases.bad_name",
                            "An alias is up to 32 letters, digits and dashes.")));
        }
        if (find(name).isPresent() || paths.resolve(name).isPresent()) {
            return Result.failure(Error.conflict(
                    "Aliases.NameTaken",
                    Text.key("controlcore.errors.aliases.name_taken", "/{name} is already a command or an alias.")
                            .with("name", name)));
        }
        if (find(command.split(" ", 2)[0].toLowerCase(Locale.ROOT)).isPresent()) {
            return Result.failure(Error.validation(
                    "Aliases.TargetIsAlias",
                    Text.key("controlcore.errors.aliases.target_alias", "An alias cannot run another alias.")));
        }
        if (command.isBlank()
                || command.chars().anyMatch(Character::isISOControl)
                || paths.resolve(command).isEmpty()) {
            return Result.failure(Error.notFound(
                    "Aliases.NoTarget",
                    Text.key("controlcore.errors.aliases.no_target", "There is no command /{command}.")
                            .with("command", command)));
        }
        if (now.size() >= settings.max()) {
            return Result.failure(Error.conflict(
                    "Aliases.TooMany",
                    Text.key("controlcore.errors.aliases.too_many", "There are already {max} aliases.")
                            .with("max", String.valueOf(settings.max()))));
        }
        Alias alias = new Alias(name, command, who, clock.now());
        try {
            register(alias);
        } catch (RuntimeException e) {
            log.error("Could not add the command alias /" + name, e);
            return Result.failure(Error.conflict(
                    "Aliases.Refused",
                    Text.key("controlcore.errors.aliases.refused", "The game would not add the command /{name}.")
                            .with("name", name)));
        }
        List<Alias> next = new ArrayList<>(now);
        next.add(alias);
        Result<Void> saved = store(next);
        if (saved.isFailure()) {
            registered.remove(name).run();
            return saved;
        }
        history.record(Kind.ALIAS, name, "", command, false);
        return Result.success();
    }

    public Result<Void> remove(String name, Optional<PlayerId> who) {
        return HeldChanges.during(() -> removeNow(name, who));
    }

    private synchronized Result<Void> removeNow(String typed, Optional<PlayerId> who) {
        if (!mayManage(who)) {
            return Result.failure(forbidden());
        }
        String name = plain(typed);
        List<Alias> next = new ArrayList<>(all());
        if (unreadable) {
            return Result.failure(unreadableError());
        }
        Optional<Alias> gone = find(name);
        if (gone.isEmpty()) {
            return Result.failure(Error.notFound(
                    "Aliases.Unknown",
                    Text.key("controlcore.errors.aliases.unknown", "There is no alias /{name}.")
                            .with("name", name)));
        }
        next.remove(gone.get());
        Result<Void> saved = store(next);
        if (saved.isFailure()) {
            return saved;
        }
        Runnable off = registered.remove(name);
        if (off != null) {
            off.run();
        }
        history.record(Kind.ALIAS, name, gone.get().command(), "", false);
        return Result.success();
    }

    /** Undoes one entry of History: {@code before} is the command it had, empty if the alias was new. */
    public Result<Void> rollback(String name, String before, Optional<PlayerId> who) {
        return before.isEmpty() ? remove(name, who) : add(name, before, who);
    }

    public String shown(String value, Translator tr) {
        return value.isEmpty() ? tr.t("controlcore.history.value.none") : "/" + value;
    }

    private void register(Alias alias) {
        registered.put(alias.name(), registrar.register(alias.name(), alias.command(), checks::mayRun));
    }

    private Optional<Alias> find(String name) {
        return all().stream().filter(alias -> alias.name().equals(name)).findFirst();
    }

    private Result<Void> store(List<Alias> next) {
        Result<Void> saved = save().write(file.write(next));
        if (saved.isSuccess()) {
            aliases = List.copyOf(next);
        }
        return saved;
    }

    private List<Alias> all() {
        if (aliases == null) {
            try {
                aliases = save().read().map(file::read).orElse(List.of());
            } catch (RuntimeException e) {
                log.error(
                        "Could not understand " + file.path() + ", so there are no command aliases ("
                                + e.getClass().getSimpleName() + ")",
                        null);
                aliases = List.of();
                unreadable = true;
            }
        }
        return aliases;
    }

    private Save save() {
        return saves.file("controlcore", file.path(), SaveFormat.version(1));
    }

    private static String unquoted(String typed) {
        String text = typed.strip();
        boolean quoted = text.length() >= 2 && text.startsWith("\"") && text.endsWith("\"");
        return quoted ? text.substring(1, text.length() - 1).strip() : text;
    }

    private static String plain(String name) {
        String text = unquoted(name).toLowerCase(Locale.ROOT);
        return text.startsWith("/") ? text.substring(1) : text;
    }

    private Error unreadableError() {
        return Error.unavailable(
                "Aliases.Unreadable",
                Text.key(
                                "controlcore.errors.aliases.unreadable",
                                "{file} has a mistake in it, so aliases can't be changed. Fix or delete it and restart.")
                        .with("file", file.path().getFileName().toString()));
    }

    static Error forbidden() {
        return Error.forbidden(
                "Aliases.Forbidden",
                Text.key("controlcore.errors.aliases.forbidden", "Only admins can use command aliases."));
    }
}
