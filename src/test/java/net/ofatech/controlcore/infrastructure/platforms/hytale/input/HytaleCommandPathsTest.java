package net.ofatech.controlcore.infrastructure.platforms.hytale.input;

import static org.assertj.core.api.Assertions.assertThat;

import com.hypixel.hytale.server.core.Message;
import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandContext;
import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.command.system.CommandSender;
import com.hypixel.hytale.server.core.command.system.arguments.types.ArgTypes;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class HytaleCommandPathsTest {

    private CommandManager previousManager;

    @BeforeEach
    void saveCommandManager() {
        previousManager = CommandManager.get();
    }

    @AfterEach
    void restoreCommandManager() throws ReflectiveOperationException {
        var instance = CommandManager.class.getDeclaredField("instance");
        instance.setAccessible(true);
        instance.set(null, previousManager);
    }

    @Test
    void nativeConfirmationIsRequiredOnlyForAnObservedRun() throws Exception {
        var command = new TestCommand("home", "home.use", true);
        command.completeRegistration();
        manager(command);
        var sender = new Sender(Set.of("home.use"));

        assertThat(HytaleCommandPaths.authorized(sender, "home")).isEmpty();
        assertThat(HytaleCommandPaths.authorized(sender, "home --confirm")).contains("home");
        assertThat(new HytaleCommandPaths().resolve("home")).contains("home");
    }

    @Test
    void aValueOptionNamedConfirmIsNotHytalesConfirmationFlag() {
        var command = new TestCommand("home", "home.use");
        command.withOptionalArg("confirm", "Ordinary option", ArgTypes.STRING);
        manager(command);

        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "home"))
                .contains("home");
    }

    @Test
    void tooFewRequiredArgumentsDoNotFireEvenWhenExtrasAreAllowed() {
        var command = new TestCommand("home", "home.use");
        command.withRequiredArg("name", "Name", ArgTypes.STRING);
        command.setAllowsExtraArguments(true);
        manager(command);
        var sender = new Sender(Set.of("home.use"));

        assertThat(HytaleCommandPaths.authorized(sender, "home")).isEmpty();
        assertThat(HytaleCommandPaths.authorized(sender, "home first second")).contains("home");
        assertThat(new HytaleCommandPaths().resolve("home")).contains("home");
    }

    @Test
    void subcommandAliasUsesTheLeafPermissionAndItsExplicitGroup() {
        var home = new TestCommand("home", "home.use");
        var set = new TestCommand("set", "home.set");
        set.addAliases("s");
        set.groups("Adventure");
        home.addSubCommand(set);
        manager(home);

        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.set")), "home s"))
                .contains("home set");
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "home s"))
                .isEmpty();
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "missing private-text"))
                .isEmpty();
    }

    @Test
    void nativeRootAliasAndOptionalArgumentUseTheirOwnPermissions() {
        var command = new TestCommand("home", "home.use");
        command.addAliases("h");
        command.withOptionalArg("note", "Note", ArgTypes.STRING).setPermission("home.note");
        assertThat(new CommandManager().register(command)).isNotNull();

        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "h"))
                .contains("home");
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "h --note=private-text"))
                .isEmpty();
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use", "home.note")), "h --note=private-text"))
                .contains("home");
    }

    @Test
    void usageVariantUsesTheAritySelectedByHytaleAndInheritsItsParentCheck() {
        var home = new TestCommand("home", "home.use");
        var variant = new TestCommand(null, "home.other");
        variant.withRequiredArg("name", "Name", ArgTypes.STRING);
        home.addUsageVariant(variant);
        manager(home);

        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "home"))
                .contains("home");
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use")), "home \"private text\""))
                .isEmpty();
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.other")), "home \"private text\""))
                .isEmpty();
        assertThat(HytaleCommandPaths.authorized(new Sender(Set.of("home.use", "home.other")), "home \"private text\""))
                .contains("home");
    }

    private static void manager(TestCommand command) {
        new CommandManager().getCommandRegistration().put(command.getName(), command);
    }

    private static final class TestCommand extends AbstractCommand {
        TestCommand(String name, String permission) {
            this(name, permission, false);
        }

        TestCommand(String name, String permission, boolean confirmation) {
            super(name, "Test command", confirmation);
            requirePermission(permission);
        }

        void groups(String group) {
            setPermissionGroups(group);
        }

        @Override
        protected CompletableFuture<Void> execute(CommandContext context) {
            throw new AssertionError("Resolving permissions must never run the command");
        }
    }

    private record Sender(Set<String> allowed) implements CommandSender {
        @Override
        public boolean hasPermission(String permission) {
            return allowed.contains(permission);
        }

        @Override
        public boolean hasPermission(String permission, boolean fallback) {
            return hasPermission(permission);
        }

        @Override
        public void sendMessage(Message message) {
            throw new AssertionError("Resolving permissions must never send a command error");
        }

        @Override
        public String getUsername() {
            return "Tester";
        }

        @Override
        public UUID getUuid() {
            return new UUID(0, 1);
        }
    }
}
