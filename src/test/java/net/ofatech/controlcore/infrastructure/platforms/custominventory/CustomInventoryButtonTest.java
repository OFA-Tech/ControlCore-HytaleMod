package net.ofatech.controlcore.infrastructure.platforms.custominventory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.supremosan.custominventory.CustomInventoryPlugin;
import com.supremosan.custominventory.api.InventoryButtonDefinition;
import net.ofatech.controlcore.api.ControlCoreApi;
import net.ofatech.controlcore.application.runtime.ModRuntime;
import net.ofatech.controlcore.domain.model.ControlPanelTab;
import net.ofatech.controlcore.domain.model.PlayerInfo;
import net.ofatech.controlcore.fakes.FakePlatform;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * The button ControlCore puts into the inventory mod's screen. The mod's own classes are stood in for by
 * {@code com.supremosan.custominventory} in the tests; what the real mod and screen do only the game shows (in-game
 * row 37b).
 */
class CustomInventoryButtonTest {

    /** The id the mod declares in the manifest of ControlCore as an optional dependency. */
    private static final String MOD = "SupremoSama:CustomInventory";

    private final FakePlatform platform = new FakePlatform();
    private final ModRuntime runtime = new ModRuntime(platform, CustomInventoryButtonTest.class.getClassLoader());

    @BeforeEach
    void reset() {
        CustomInventoryPlugin.reset();
    }

    @AfterEach
    void shutDown() {
        runtime.shutdown();
        CustomInventoryPlugin.reset();
    }

    private InventoryButtonDefinition start() {
        platform.mods.loaded.add(MOD);
        runtime.setup();
        runtime.start();
        return CustomInventoryPlugin.REGISTERED.isEmpty() ? null : CustomInventoryPlugin.REGISTERED.getFirst();
    }

    @Test
    void withoutTheInventoryModNoButtonIsRegisteredAndNothingIsSaidOfIt() {
        runtime.setup();
        runtime.start();

        assertThat(CustomInventoryPlugin.REGISTERED).isEmpty();
        assertThat(platform.log.contains("Integration with " + MOD)).isFalse();
        assertThat(platform.log.contains("Integrated with " + MOD)).isFalse();
        assertThat(ControlCoreApi.get().controlPanel().isAvailable()).isTrue();
    }

    @Test
    void withTheInventoryModOneButtonIsRegisteredWithTheNameAndPlaceControlCoreAsks() {
        InventoryButtonDefinition button = start();

        assertThat(CustomInventoryPlugin.REGISTERED).hasSize(1);
        assertThat(button.id()).isEqualTo("controlcore:panel");
        assertThat(button.title()).isEqualTo("ControlCore");
        assertThat(button.order()).isEqualTo(100);
    }

    @Test
    void pressingTheButtonOpensTheControlPanelForThatPlayer() {
        InventoryButtonDefinition button = start();
        PlayerInfo player = platform.players.join("Builder");

        button.action()
                .accept(new CustomInventoryPlugin.ButtonContext(player.id().value()));

        assertThat(platform.controlPanel.opened)
                .extracting(opened -> opened.player())
                .containsExactly(player.id());
    }

    @Test
    void thePanelOpensOnTheStartPageNotOnAPageOfAWholeCommand() {
        InventoryButtonDefinition button = start();
        PlayerInfo player = platform.players.join("Builder");

        button.action()
                .accept(new CustomInventoryPlugin.ButtonContext(player.id().value()));

        assertThat(platform.controlPanel.lastTab).isEqualTo(ControlPanelTab.HOME);
    }

    @Test
    void aPlayerWhoIsNotOnTheServerGetsNoPanelAndTheRefusalIsLogged() {
        InventoryButtonDefinition button = start();
        PlayerInfo player = platform.players.join("Builder");
        platform.players.leave(player);

        button.action()
                .accept(new CustomInventoryPlugin.ButtonContext(player.id().value()));

        assertThat(platform.controlPanel.opened).isEmpty();
        assertThat(platform.log.contains("Could not open the control panel for"))
                .isTrue();
    }

    @Test
    void aContextTheModDoesNotGiveLikeThatIsRefusedWithAnExplainingError() {
        InventoryButtonDefinition button = start();

        assertThatThrownBy(() -> button.action().accept(new Object()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("CustomInventory passed an unexpected context");
        assertThat(platform.controlPanel.opened).isEmpty();
    }

    @Test
    void theButtonIsTakenOutAgainWhenControlCoreStops() {
        start();

        runtime.shutdown();

        assertThat(CustomInventoryPlugin.CLOSED).containsExactly("controlcore:panel");
    }

    @Test
    void anInventoryModThatRefusesTheButtonDoesNotStopControlCore() {
        CustomInventoryPlugin.rejects = new IllegalArgumentException("order taken");

        start();

        assertThat(CustomInventoryPlugin.REGISTERED).isEmpty();
        assertThat(platform.log.contains("Integration with " + MOD + " failed")).isTrue();
        assertThat(ControlCoreApi.get().controlPanel().isAvailable()).isTrue();
    }

    @Test
    void aVersionOfTheModWithoutTheButtonApiIsSaidClearly() {
        ClassLoader withoutTheApi = new ClassLoader(null) {};

        assertThatThrownBy(() -> CustomInventoryButton.install(withoutTheApi, null, platform.log))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("This CustomInventory version has no supported button API");
    }
}
