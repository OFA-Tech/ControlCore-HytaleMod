package net.ofatech.controlcore.infrastructure.platforms.hytale.event;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.component.CommandBuffer;
import com.hypixel.hytale.component.Ref;
import com.hypixel.hytale.component.Store;
import com.hypixel.hytale.component.dependency.Dependency;
import com.hypixel.hytale.component.dependency.DependencyGraph;
import com.hypixel.hytale.component.dependency.Order;
import com.hypixel.hytale.component.dependency.SystemDependency;
import com.hypixel.hytale.component.query.Query;
import com.hypixel.hytale.component.system.ISystem;
import com.hypixel.hytale.server.core.asset.type.gameplay.DeathConfig.ItemsLossMode;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathComponent;
import com.hypixel.hytale.server.core.modules.entity.damage.DeathSystems;
import com.hypixel.hytale.server.core.universe.world.storage.EntityStore;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.model.players.DeathRule;
import net.ofatech.controlcore.domain.model.players.DeathRules.Outcome;
import net.ofatech.controlcore.domain.model.players.DeathRules.Source;
import net.ofatech.controlcore.domain.ports.game.DeathGate;
import net.ofatech.controlcore.fakes.RecordingLog;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HytaleDeathGateTest {

    private final RecordingLog log = new RecordingLog();
    private final PlayerId player = PlayerId.of(UUID.randomUUID());
    private final DeathComponent death = new DeathComponent() {};

    @BeforeEach
    void theGamesOwnPenalty() {
        death.setItemsLossMode(ItemsLossMode.CONFIGURED);
        death.setItemsAmountLossPercentage(50);
        death.setItemsDurabilityLossPercentage(10);
    }

    private void die(Source source, DeathRule rule) {
        die((id, world, gameKeepsItems) -> new Outcome(source, rule));
    }

    private void die(DeathGate.Rules rules) {
        HytaleDeathGate.apply(rules, log, player, "default", death);
    }

    private void assertPenalty(ItemsLossMode mode, double items, double wear) {
        assertThat(death.getItemsLossMode()).isEqualTo(mode);
        assertThat(death.getItemsAmountLossPercentage()).isEqualTo(items);
        assertThat(death.getItemsDurabilityLossPercentage()).isEqualTo(wear);
    }

    @Test
    void keepLosesNoItemsAndWearsNoGear() {
        die(Source.PLAYER, DeathRule.KEEP);

        assertPenalty(ItemsLossMode.NONE, 0, 0);
    }

    @Test
    void dropLosesEverythingAndLeavesGearWearToTheGame() {
        die(Source.WORLD, DeathRule.DROP);

        assertPenalty(ItemsLossMode.ALL, 50, 10);
    }

    @Test
    void customSetsBothAndZeroItemsStaysConfiguredBecauseTheGameThenSkipsItemLoss() {
        die(Source.SERVER, DeathRule.custom(0, 25));

        assertPenalty(ItemsLossMode.CONFIGURED, 0, 25);
    }

    @Test
    void noRuleLeavesTheGamesOwnPenalty() {
        die(Source.GAME, DeathRule.DEFAULT);

        assertPenalty(ItemsLossMode.CONFIGURED, 50, 10);
    }

    @Test
    void aFailingRuleLeavesTheGamesOwnPenaltyAndIsLogged() {
        die((id, world, gameKeepsItems) -> {
            throw new IllegalStateException("broken");
        });

        assertPenalty(ItemsLossMode.CONFIGURED, 50, 10);
        assertThat(log.lines).anyMatch(line -> line.contains(player.toString()));
    }

    @Test
    void theRulesHearWhenThePlaceAlreadyKeepsItems() {
        death.setItemsLossMode(ItemsLossMode.NONE);

        die((id, world, gameKeepsItems) -> new Outcome(Source.WORLD, gameKeepsItems ? DeathRule.DROP : DeathRule.KEEP));

        assertThat(death.getItemsLossMode()).isEqualTo(ItemsLossMode.ALL);
    }

    @Test
    void ourRuleRunsBeforeOtherModsReadThePenaltyWhicheverRegistersFirst() {
        ISystem<EntityStore> game = new DeathSystems.PlayerDropItemsConfig();
        ISystem<EntityStore> ours = new HytaleDeathGate.DeathRuleSystem(
                (id, world, keeps) -> new Outcome(Source.GAME, DeathRule.DEFAULT),
                log,
                () -> DeathGate.DeathObserver.NONE);
        ISystem<EntityStore> otherMod = new OtherModsDeathSystem();

        assertThat(sorted(List.of(game, ours, otherMod))).containsExactly(game, ours, otherMod);
        assertThat(sorted(List.of(otherMod, ours, game))).containsExactly(game, ours, otherMod);
        assertThat(sorted(List.of(otherMod, game, ours))).containsExactly(game, ours, otherMod);
    }

    @Test
    void ourRuleRunsBeforeTheGameDropsItems() {
        assertThat(new HytaleDeathGate.DeathRuleSystem(null, log, () -> DeathGate.DeathObserver.NONE).getDependencies())
                .anyMatch(dependency -> dependency.getOrder() == Order.BEFORE
                        && dependency instanceof SystemDependency<?, ?> system
                        && system.getSystemClass() == DeathSystems.DropPlayerDeathItems.class);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static List<ISystem<EntityStore>> sorted(List<ISystem<EntityStore>> systems) {
        DependencyGraph<EntityStore> graph = new DependencyGraph<>(systems.toArray(ISystem[]::new));
        graph.resolveEdges(null);
        ISystem<EntityStore>[] sorted = new ISystem[systems.size()];
        graph.sort(sorted);
        return List.of(sorted);
    }

    /** Declares what CustomInventory 0.1.4 declares for its extra gear slots. */
    private static final class OtherModsDeathSystem extends DeathSystems.OnDeathSystem {

        @Override
        public Set<Dependency<EntityStore>> getDependencies() {
            return Set.of(new SystemDependency<>(Order.AFTER, DeathSystems.PlayerDropItemsConfig.class));
        }

        @Override
        public Query<EntityStore> getQuery() {
            return null;
        }

        @Override
        public void onComponentAdded(
                Ref<EntityStore> ref,
                DeathComponent death,
                Store<EntityStore> store,
                CommandBuffer<EntityStore> commands) {}
    }
}
