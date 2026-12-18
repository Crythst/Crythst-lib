package io.mikaple.crythst.integration.minecraft.perm;

import net.minecraft.server.permissions.PermissionCheck;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import io.mikaple.crythst.api.perm.GroupData;
import io.mikaple.crythst.api.perm.PermissionContext;
import io.mikaple.crythst.api.perm.PermissionEntry;
import io.mikaple.crythst.api.perm.PermissionExplanation;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.PermissionTrace;
import io.mikaple.crythst.api.perm.Perms;
import io.mikaple.crythst.api.perm.Subject;
import io.mikaple.crythst.api.perm.UserData;
import io.mikaple.crythst.integration.minecraft.CommandSuggestions;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * {@code /perm} command tree for the permission module.
 *
 * <p>Admin branches require vanilla gamemaster permission. The one-argument
 * {@code /perm check <node>} branch is available to every player and checks
 * themselves; the two-argument form requires moderator permission.</p>
 *
 * <p>Wire this with the Fabric command callback; it does not touch
 * {@code CrythstCommand}:</p>
 * <pre>{@code
 * CommandRegistrationCallback.EVENT.register(PermCommand::registerCommands);
 * }</pre>
 */
public final class PermCommand {
    private PermCommand() {
    }

    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                        CommandBuildContext buildContext,
                                        Commands.CommandSelection selection) {
        dispatcher.register(Commands.literal("perm")
                .then(Commands.literal("reload")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .executes(PermCommand::reload))
                .then(Commands.literal("user")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .then(Commands.argument("target", StringArgumentType.word())
                                .suggests(CommandSuggestions.serverOnly(PermCommand::suggestTargets))
                                .then(Commands.literal("info")
                                        .executes(PermCommand::userInfo))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("node", PermissionNodeArgument.argument())
                                                .then(Commands.literal("true")
                                                        .executes(context -> setUserNode(context, true)))
                                                .then(Commands.literal("false")
                                                        .executes(context -> setUserNode(context, false)))))
                                .then(Commands.literal("unset")
                                        .then(Commands.argument("node", PermissionNodeArgument.argument())
                                                .executes(PermCommand::unsetUserNode)))
                                .then(Commands.literal("parent")
                                        .then(Commands.literal("add")
                                                .then(Commands.argument("group", StringArgumentType.word())
                                                        .suggests(CommandSuggestions.serverOnly(PermCommand::suggestGroups))
                                                        .executes(PermCommand::addUserParent)))
                                        .then(Commands.literal("remove")
                                                .then(Commands.argument("group", StringArgumentType.word())
                                                        .suggests(CommandSuggestions.serverOnly(PermCommand::suggestGroups))
                                                        .executes(PermCommand::removeUserParent))))))
                .then(Commands.literal("group")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .then(Commands.argument("name", StringArgumentType.word())
                                .suggests(CommandSuggestions.serverOnly(PermCommand::suggestGroups))
                                .then(Commands.literal("info")
                                        .executes(PermCommand::groupInfo))
                                .then(Commands.literal("create")
                                        .executes(PermCommand::createGroup))
                                .then(Commands.literal("delete")
                                        .executes(PermCommand::deleteGroup))
                                .then(Commands.literal("set")
                                        .then(Commands.argument("node", PermissionNodeArgument.argument())
                                                .then(Commands.literal("true")
                                                        .executes(context -> setGroupNode(context, true)))
                                                .then(Commands.literal("false")
                                                        .executes(context -> setGroupNode(context, false)))))
                                .then(Commands.literal("unset")
                                        .then(Commands.argument("node", PermissionNodeArgument.argument())
                                                .executes(PermCommand::unsetGroupNode)))
                                .then(Commands.literal("parent")
                                        .then(Commands.literal("add")
                                                .then(Commands.argument("parent", StringArgumentType.word())
                                                        .suggests(CommandSuggestions.serverOnly(PermCommand::suggestGroups))
                                                        .executes(PermCommand::addGroupParent)))
                                        .then(Commands.literal("remove")
                                                .then(Commands.argument("parent", StringArgumentType.word())
                                                        .suggests(CommandSuggestions.serverOnly(PermCommand::suggestGroups))
                                                        .executes(PermCommand::removeGroupParent))))))
                .then(Commands.literal("check")
                        .then(Commands.argument("first", PermissionNodeArgument.argument())
                                .executes(PermCommand::checkSelf)
                                .then(Commands.argument("second", PermissionNodeArgument.argument())
                                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_MODERATOR)))
                                        .executes(PermCommand::checkOther)))));
    }

    private static int reload(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        PermModule.reload(source.getServer());
        final PermissionModel model = PermModule.manager().model();
        source.sendSuccess(() -> Component.literal("Crythst permissions reloaded: "
                + model.users().size() + " user(s), "
                + model.groups().size() + " group(s), default '" + model.defaultGroup() + "'"), true);
        return 1;
    }

    private static int userInfo(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final ResolvedUser resolved = resolveUser(source,
                StringArgumentType.getString(context, "target"), false);
        if (resolved == null) {
            return failure(source, "unknown user '" + StringArgumentType.getString(context, "target") + "'");
        }
        final UserData user = PermModule.manager().model().user(resolved.uuid())
                .orElse(new UserData(resolved.uuid(), resolved.name()));
        final String name = user.name() == null ? user.uuid().toString() : user.name();
        source.sendSuccess(() -> Component.literal("Permissions for " + name
                + " (" + user.uuid() + ")"), false);
        source.sendSuccess(() -> Component.literal("  direct groups: "
                + (user.parents().isEmpty() ? "(none)" : String.join(", ", user.parents()))
                + "; default group '" + PermModule.manager().model().defaultGroup()
                + "' applies automatically"), false);
        source.sendSuccess(() -> Component.literal("  direct nodes: " + describeNodes(user.nodes())), false);
        return 1;
    }

    private static int setUserNode(CommandContext<CommandSourceStack> context, boolean allow) {
        final CommandSourceStack source = context.getSource();
        final String target = StringArgumentType.getString(context, "target");
        final ResolvedUser resolved = resolveUser(source, target, true);
        if (resolved == null) {
            return failure(source, "unknown user '" + target + "'");
        }
        final String node = PermissionNodeArgument.getNode(context, "node");
        try {
            PermModule.manager().setUserNode(resolved.uuid(), resolved.name(), node, allow);
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("User " + display(resolved)
                + ": " + (allow ? "allow " : "deny ") + node), true);
        return 1;
    }

    private static int unsetUserNode(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String target = StringArgumentType.getString(context, "target");
        final ResolvedUser resolved = resolveUser(source, target, false);
        if (resolved == null) {
            return failure(source, "unknown user '" + target + "'");
        }
        final String node = PermissionNodeArgument.getNode(context, "node");
        final boolean removed;
        try {
            removed = PermModule.manager().unsetUserNode(resolved.uuid(), node);
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (removed) {
            PermModule.save(source.getServer());
        }
        source.sendSuccess(() -> Component.literal("User " + display(resolved) + ": "
                + (removed ? "unset " : "had no direct entry for ") + node), true);
        return removed ? 1 : 0;
    }

    private static int addUserParent(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String target = StringArgumentType.getString(context, "target");
        final ResolvedUser resolved = resolveUser(source, target, true);
        if (resolved == null) {
            return failure(source, "unknown user '" + target + "'");
        }
        final String group;
        try {
            group = Subject.normaliseGroupName(StringArgumentType.getString(context, "group"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (PermModule.manager().model().group(group).isEmpty()) {
            return failure(source, "unknown group '" + group + "'");
        }
        PermModule.manager().addUserParent(resolved.uuid(), resolved.name(), group);
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("User " + display(resolved)
                + ": added parent group " + group), true);
        return 1;
    }

    private static int removeUserParent(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String target = StringArgumentType.getString(context, "target");
        final ResolvedUser resolved = resolveUser(source, target, false);
        if (resolved == null) {
            return failure(source, "unknown user '" + target + "'");
        }
        final String group;
        try {
            group = Subject.normaliseGroupName(StringArgumentType.getString(context, "group"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        final boolean removed = PermModule.manager().removeUserParent(resolved.uuid(), group);
        if (removed) {
            PermModule.save(source.getServer());
        }
        source.sendSuccess(() -> Component.literal("User " + display(resolved) + ": "
                + (removed ? "removed parent group " : "was not in group ") + group), true);
        return removed ? 1 : 0;
    }

    private static int groupInfo(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        final GroupData group = PermModule.manager().model().group(name).orElse(null);
        if (group == null) {
            return failure(source, "unknown group '" + name + "'");
        }
        source.sendSuccess(() -> Component.literal("Group " + group.name()
                + (group.name().equals(PermModule.manager().model().defaultGroup())
                ? " (default group)" : "")), false);
        source.sendSuccess(() -> Component.literal("  parents: "
                + (group.parents().isEmpty() ? "(none)" : String.join(", ", group.parents()))), false);
        source.sendSuccess(() -> Component.literal("  nodes: " + describeNodes(group.nodes())), false);
        return 1;
    }

    private static int createGroup(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (!PermModule.manager().createGroup(name)) {
            return failure(source, "group '" + name + "' already exists");
        }
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("Created group " + name), true);
        return 1;
    }

    private static int deleteGroup(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (name.equals(PermModule.manager().model().defaultGroup())) {
            return failure(source, "the default group cannot be deleted");
        }
        if (!PermModule.manager().deleteGroup(name)) {
            return failure(source, "unknown group '" + name + "'");
        }
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("Deleted group " + name), true);
        return 1;
    }

    private static int setGroupNode(CommandContext<CommandSourceStack> context, boolean allow) {
        final CommandSourceStack source = context.getSource();
        final String name;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        final String node = PermissionNodeArgument.getNode(context, "node");
        try {
            if (!PermModule.manager().setGroupNode(name, node, allow)) {
                return failure(source, "unknown group '" + name + "'");
            }
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("Group " + name + ": "
                + (allow ? "allow " : "deny ") + node), true);
        return 1;
    }

    private static int unsetGroupNode(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        final String node = PermissionNodeArgument.getNode(context, "node");
        final boolean removed;
        try {
            removed = PermModule.manager().unsetGroupNode(name, node);
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (removed) {
            PermModule.save(source.getServer());
        }
        source.sendSuccess(() -> Component.literal("Group " + name + ": "
                + (removed ? "unset " : "had no entry for ") + node), true);
        return removed ? 1 : 0;
    }

    private static int addGroupParent(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        final String parent;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
            parent = Subject.normaliseGroupName(StringArgumentType.getString(context, "parent"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        if (name.equals(parent)) {
            return failure(source, "a group cannot be its own parent");
        }
        if (PermModule.manager().model().group(name).isEmpty()) {
            return failure(source, "unknown group '" + name + "'");
        }
        if (PermModule.manager().model().group(parent).isEmpty()) {
            return failure(source, "unknown parent group '" + parent + "'");
        }
        PermModule.manager().addGroupParent(name, parent);
        PermModule.save(source.getServer());
        source.sendSuccess(() -> Component.literal("Group " + name
                + ": added parent group " + parent), true);
        return 1;
    }

    private static int removeGroupParent(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name;
        final String parent;
        try {
            name = Subject.normaliseGroupName(StringArgumentType.getString(context, "name"));
            parent = Subject.normaliseGroupName(StringArgumentType.getString(context, "parent"));
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        final boolean removed = PermModule.manager().removeGroupParent(name, parent);
        if (removed) {
            PermModule.save(source.getServer());
        }
        source.sendSuccess(() -> Component.literal("Group " + name + ": "
                + (removed ? "removed parent group " : "had no parent group ") + parent), true);
        return removed ? 1 : 0;
    }

    private static int checkSelf(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String node = PermissionNodeArgument.getNode(context, "first");
        final PermissionExplanation explanation;
        try {
            explanation = Perms.check(source, node);
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        sendExplanation(source, explanation);
        return explanation.allowed() ? 1 : 0;
    }

    private static int checkOther(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String target = PermissionNodeArgument.getNode(context, "first");
        final String node = PermissionNodeArgument.getNode(context, "second");
        final ResolvedUser resolved = resolveUser(source, target, false);
        if (resolved == null) {
            return failure(source, "unknown user '" + target + "'");
        }
        final MinecraftServer server = source.getServer();
        final ServerPlayer online = server.getPlayerList().getPlayer(resolved.uuid());
        final PermissionContext permissionContext = online == null
                ? Perms.context(source.getLevel())
                : Perms.context(online.level());
        final PermissionExplanation explanation;
        try {
            explanation = Perms.explain(
                    Subject.user(resolved.uuid(), resolved.name()), node, permissionContext);
        } catch (RuntimeException error) {
            return failure(source, error.getMessage());
        }
        sendExplanation(source, explanation);
        return explanation.allowed() ? 1 : 0;
    }

    private static void sendExplanation(CommandSourceStack source,
                                        PermissionExplanation explanation) {
        source.sendSuccess(() -> Component.literal(explanation.describe()),
                explanation.allowed());
        for (PermissionTrace trace : explanation.considered()) {
            source.sendSuccess(() -> Component.literal("  " + trace.describe()), false);
        }
    }

    private static @Nullable ResolvedUser resolveUser(CommandSourceStack source,
                                                      String target,
                                                      boolean create) {
        final MinecraftServer server = source.getServer();
        final UUID uuid = parseUuid(target);
        if (uuid != null) {
            final UserData stored = PermModule.manager().model().user(uuid).orElse(null);
            final ServerPlayer online = server.getPlayerList().getPlayer(uuid);
            if (stored == null && online == null) {
                if (!create) {
                    return null;
                }
                PermModule.manager().ensureUser(uuid, null);
                return new ResolvedUser(uuid, null);
            }
            final String name = online != null ? online.getScoreboardName()
                    : stored == null ? null : stored.name();
            if (create) {
                PermModule.manager().ensureUser(uuid, name);
            }
            return new ResolvedUser(uuid, name);
        }

        final ServerPlayer online = server.getPlayerList().getPlayerByName(target);
        if (online != null) {
            if (create) {
                PermModule.manager().ensureUser(online.getUUID(), online.getScoreboardName());
            }
            return new ResolvedUser(online.getUUID(), online.getScoreboardName());
        }

        final UserData stored = PermModule.manager().model().userByName(target).orElse(null);
        if (stored == null) {
            return null;
        }
        if (create) {
            PermModule.manager().ensureUser(stored.uuid(), stored.name());
        }
        return new ResolvedUser(stored.uuid(), stored.name());
    }

    private static @Nullable UUID parseUuid(String value) {
        if (value == null || value.indexOf('-') < 0) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String display(ResolvedUser user) {
        return user.name() == null ? user.uuid().toString() : user.name();
    }

    private static String describeNodes(List<PermissionEntry> nodes) {
        if (nodes.isEmpty()) {
            return "(none)";
        }
        final StringBuilder out = new StringBuilder();
        for (PermissionEntry entry : nodes) {
            if (!out.isEmpty()) {
                out.append(", ");
            }
            out.append(entry.allow() ? "allow " : "deny ").append(entry.node());
            if (!entry.context().isEmpty()) {
                out.append(' ').append(entry.context().describe());
            }
        }
        return out.toString();
    }

    private static int failure(CommandSourceStack source, String message) {
        source.sendFailure(Component.literal("Crythst permissions: " + message));
        return 0;
    }

    private static CompletableFuture<Suggestions> suggestTargets(
            MinecraftServer server, CommandSourceStack source, SuggestionsBuilder builder) {
        final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            names.add(player.getScoreboardName());
        }
        for (UserData user : PermModule.manager().model().users().values()) {
            if (user.name() != null) {
                names.add(user.name());
            }
        }
        return SharedSuggestionProvider.suggest(names, builder);
    }

    private static CompletableFuture<Suggestions> suggestGroups(
            MinecraftServer server, CommandSourceStack source, SuggestionsBuilder builder) {
        return SharedSuggestionProvider.suggest(
                PermModule.manager().model().groups().keySet(), builder);
    }

    private record ResolvedUser(UUID uuid, @Nullable String name) {
    }
}
