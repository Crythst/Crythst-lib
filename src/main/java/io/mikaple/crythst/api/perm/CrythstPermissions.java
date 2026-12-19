package io.mikaple.crythst.api.perm;

import net.fabricmc.fabric.api.permission.v1.PermissionContext;
import net.fabricmc.fabric.api.permission.v1.PermissionPredicates;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.permissions.Permissions;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Shared command permission checks.
 *
 * <p>Every Crythst debug/control command is restricted to vanilla gamemaster
 * (OP level 2) sources <em>or</em> subjects granted the matching Crythst
 * permission node. The vanilla permission check stays first so existing OP
 * and console workflows do not require a permission file; otherwise the node
 * is evaluated through {@link Perms}.</p>
 */
public final class CrythstPermissions {
    private CrythstPermissions() {
    }

    /** True when {@code source} is OP/gamemaster or has {@code node}. */
    public static boolean allowed(CommandSourceStack source, String node) {
        if (source == null || node == null) {
            return false;
        }
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        return Perms.has(source, node);
    }

    /** True when {@code source} is OP/gamemaster or has any of {@code nodes}. */
    public static boolean allowedAny(CommandSourceStack source, String... nodes) {
        if (source == null) {
            return false;
        }
        if (source.permissions().hasPermission(Permissions.COMMANDS_GAMEMASTER)) {
            return true;
        }
        if (nodes == null) {
            return false;
        }
        for (String node : nodes) {
            if (node != null && !node.isEmpty() && Perms.has(source, node)) {
                return true;
            }
        }
        return false;
    }

    /** Command-tree predicate for {@link #allowed(CommandSourceStack, String)}. */
    public static Predicate<CommandSourceStack> require(String node) {
        final String required = Objects.requireNonNull(node, "node");
        return PermissionPredicates.custom(context -> {
            final CommandSourceStack source =
                    context.get(PermissionContext.COMMAND_SOURCE_STACK);
            return source != null && allowed(source, required);
        }, false);
    }

    /** Command-tree predicate for {@link #allowedAny(CommandSourceStack, String...)}. */
    public static Predicate<CommandSourceStack> requireAny(String... nodes) {
        final String[] required = nodes == null ? new String[0] : nodes.clone();
        return PermissionPredicates.custom(context -> {
            final CommandSourceStack source =
                    context.get(PermissionContext.COMMAND_SOURCE_STACK);
            return source != null && allowedAny(source, required);
        }, false);
    }
}
