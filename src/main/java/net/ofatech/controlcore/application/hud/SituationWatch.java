package net.ofatech.controlcore.application.hud;

import com.google.auto.service.AutoService;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.ofatech.controlcore.application.automation.AutomationService;
import net.ofatech.controlcore.application.component.FeatureModule;
import net.ofatech.controlcore.application.component.ModuleContext;
import net.ofatech.controlcore.domain.guard.Failures;
import net.ofatech.controlcore.domain.guard.RepeatedFailure;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.domain.ports.game.PlayerContext;
import net.ofatech.controlcore.domain.ports.game.Players;
import net.ofatech.controlcore.domain.ports.game.Scheduler;
import net.ofatech.controlcore.domain.ports.system.Log;

@AutoService(FeatureModule.class)
public final class SituationWatch implements FeatureModule {

    static final Duration EVERY = Duration.ofSeconds(1);

    private final Map<PlayerId, RepeatedFailure> unreadable = new ConcurrentHashMap<>();
    private final PlayerContext context;
    private final HudService hud;
    private final AutomationService automation;
    private final Players players;
    private final Scheduler scheduler;
    private final Log log;
    private final Map<PlayerId, PlayerContext.Context> last = new ConcurrentHashMap<>();
    private final Set<PlayerId> hudBehind = ConcurrentHashMap.newKeySet();
    private Scheduler.ScheduledTask task;

    public SituationWatch(
            PlayerContext context,
            HudService hud,
            AutomationService automation,
            Players players,
            Scheduler scheduler,
            Log log) {
        this.log = log;
        this.context = context;
        this.hud = hud;
        this.automation = automation;
        this.players = players;
        this.scheduler = scheduler;
    }

    @Override
    public void setup(ModuleContext moduleContext) {}

    @Override
    public void start(ModuleContext moduleContext) {
        task = scheduler.schedule(EVERY, EVERY, this::check);
    }

    void check() {
        Map<PlayerId, PlayerContext.Context> seen = new ConcurrentHashMap<>();
        for (PlayerInfo player : players.online()) {
            PlayerContext.Context before = last.get(player.id());
            PlayerContext.Context now;
            try {
                now = context.current(player.id());
                unreadable.remove(player.id());
            } catch (Throwable e) {
                // One player's world must not keep the others from being looked at.
                if (before != null) {
                    seen.put(player.id(), before);
                }
                unreadable
                        .computeIfAbsent(player.id(), id -> new RepeatedFailure(System::nanoTime))
                        .log(log, "Could not look at the situation of " + player.name(), e);
                Failures.throwIfFatal(e);
                continue;
            }
            seen.put(player.id(), now);
            boolean changed = before != null && !before.equals(now);
            if (changed && before.inCombat() != now.inCombat()) {
                try {
                    automation.onCombat(player, now.inCombat());
                } catch (Throwable e) {
                    log.error("Could not run the combat rules of " + player.name(), e);
                    Failures.throwIfFatal(e);
                }
            }
            if (hud.unshown(player.id()) || ((changed || hudBehind.contains(player.id())) && hud.hasSituationRules())) {
                try {
                    hud.contextChanged(player.id());
                    hudBehind.remove(player.id());
                } catch (Throwable e) {
                    if (hudBehind.add(player.id())) {
                        log.error("Could not update the HUD of " + player.name(), e);
                        Failures.throwIfFatal(e);
                    }
                }
            }
        }
        hudBehind.retainAll(seen.keySet());
        unreadable
                .keySet()
                .retainAll(players.online().stream().map(PlayerInfo::id).toList());
        last.clear();
        last.putAll(seen);
    }

    @Override
    public void shutdown() {
        if (task != null) {
            task.cancel();
        }
    }
}
