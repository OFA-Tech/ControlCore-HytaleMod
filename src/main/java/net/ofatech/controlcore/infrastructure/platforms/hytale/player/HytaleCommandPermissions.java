package net.ofatech.controlcore.infrastructure.platforms.hytale.player;

import com.hypixel.hytale.server.core.command.system.AbstractCommand;
import com.hypixel.hytale.server.core.command.system.CommandManager;
import com.hypixel.hytale.server.core.permissions.PermissionsModule;
import java.util.List;
import java.util.Optional;
import net.ofatech.controlcore.domain.model.PlayerId;
import net.ofatech.controlcore.domain.ports.game.CommandPermissions;

/**
 * Asks what Hytale's own {@code AbstractCommand.hasPermission} asks, from the registered command itself, so no node
 * name is copied here: the command's own permission, and its parent's unless the command has permission groups. A
 * usage variant has its parent as parent, so it needs the parent's permission as well.
 */
public final class HytaleCommandPermissions implements CommandPermissions {

    @Override
    public Optional<Boolean> may(PlayerId player, List<String> command) {
        return resolve(player, command, -1);
    }

    @Override
    public Optional<Boolean> mayVariant(PlayerId player, List<String> command, int requiredArguments) {
        return resolve(player, command, requiredArguments);
    }

    private static Optional<Boolean> resolve(PlayerId player, List<String> command, int variantArguments) {
        if (command.isEmpty()) {
            return Optional.empty();
        }
        AbstractCommand current = CommandManager.get().getCommandRegistration().get(command.getFirst());
        if (current == null) {
            return Optional.empty();
        }
        boolean parentMay = has(player, current);
        for (String word : command.subList(1, command.size())) {
            AbstractCommand sub = current.getSubCommand(word);
            if (sub == null) {
                return Optional.empty();
            }
            parentMay = has(player, sub) && (sub.getPermissionGroups() != null || parentMay);
            current = sub;
        }
        if (variantArguments >= 0) {
            AbstractCommand variant = current.getVariantByArgCount(variantArguments);
            if (variant == null) {
                return Optional.empty();
            }
            parentMay = has(player, variant) && (variant.getPermissionGroups() != null || parentMay);
        }
        return Optional.of(parentMay);
    }

    private static boolean has(PlayerId player, AbstractCommand command) {
        String node = command.getPermission();
        return node == null || PermissionsModule.get().hasPermission(player.value(), node);
    }
}
