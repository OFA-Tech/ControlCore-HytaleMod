package net.ofatech.controlcore.application.hub;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;
import net.ofatech.controlcore.api.HubShortcutsApi;
import net.ofatech.controlcore.application.history.ChangeContext;
import net.ofatech.controlcore.application.players.PlayerDirectory;
import net.ofatech.controlcore.domain.guard.Guard;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Actor;
import net.ofatech.controlcore.domain.model.history.ChangeRecord.Source;
import net.ofatech.controlcore.domain.model.hub.Shortcut;
import net.ofatech.controlcore.domain.result.Result;

/** Shortcuts as mods see them: with full rights, or with one player's. */
record HubShortcuts(ShortcutService shortcuts, PlayerDirectory directory, Optional<PlayerId> who)
        implements HubShortcutsApi {

    @Override
    public HubShortcutsApi actingFor(PlayerId player) {
        return new HubShortcuts(shortcuts, directory, Optional.of(Guard.notNull(player, "player")));
    }

    @Override
    public List<Shortcut> list() {
        return shortcuts.list(who);
    }

    @Override
    public Result<Void> add(Shortcut shortcut) {
        return as(() -> shortcuts.add(shortcut, who));
    }

    @Override
    public Result<Void> edit(String name, Shortcut shortcut) {
        return as(() -> shortcuts.edit(Guard.notNull(name, "name"), shortcut, who));
    }

    @Override
    public Result<Void> remove(String name) {
        return as(() -> shortcuts.remove(Guard.notNull(name, "name"), who));
    }

    @Override
    public Result<Void> run(PlayerId player, String name) {
        if (!shortcuts.mayManage(who)) {
            return Result.failure(ShortcutService.forbidden());
        }
        return shortcuts.run(Guard.notNull(player, "player"), Guard.notNull(name, "name"));
    }

    private Result<Void> as(Supplier<Result<Void>> work) {
        return who.map(player -> ChangeContext.as(
                        new ChangeContext.Attribution(Actor.player(player, directory.nameOf(player)), Source.API, 0),
                        work))
                .orElseGet(work);
    }
}
