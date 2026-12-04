package io.mikaple.crythst.api.perm;

import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.UUID;

/**
 * Static facade for permission checks.
 *
 * <p>World, blueprint and player-event modules should call this class instead
 * of depending on {@code PermCommand} or the storage module. The service is
 * installed by the server-side permission module; before installation the
 * facade denies everything, which is the safe default.</p>
 *
 * <p>Use the Minecraft overloads for ordinary gameplay checks:</p>
 * <pre>{@code
 * if (!Perms.has(player, "crythst.world.region.create")) {
 *     return;
 * }
 * }</pre>
 *
 * <p>Region-aware code can build its own context and call the pure overloads:</p>
 * <pre>{@code
 * final PermissionContext context = Perms.context(player.level())
 *         .with(PermissionContext.REGION, regionName);
 * final boolean allowed = Perms.has(Perms.subject(player),
 *         "crythst.world.fill", context);
 * }</pre>
 *
 * <p>Node naming conventions are documented on {@link PermissionService}.</p>
 */
public final class Perms {
    /** Synthetic subject used for console, command blocks and other non-player sources. */
    public static final Subject CONSOLE = Subject.user(new UUID(0L, 0L), "console");

    private static volatile PermissionService service = PermissionModel.defaults();

    private Perms() {
    }

    /**
     * Replaces the active service. Called by the permission storage module
     * during startup; other modules normally do not need to call it.
     */
    public static void install(PermissionService newService) {
        service = Objects.requireNonNull(newService, "service");
    }

    /** The currently installed service. Never {@code null}. */
    public static PermissionService service() {
        return service;
    }

    public static boolean has(Subject subject, String node, PermissionContext context) {
        return service().has(subject, node, context);
    }

    public static boolean has(Subject subject, String node) {
        return service().has(subject, node, PermissionContext.empty());
    }

    public static boolean has(UUID uuid, String node, PermissionContext context) {
        return service().has(Subject.user(uuid), node, context);
    }

    public static PermissionExplanation explain(Subject subject, String node,
                                                PermissionContext context) {
        return service().explain(subject, node, context);
    }

    public static PermissionExplanation explain(Subject subject, String node) {
        return service().explain(subject, node, PermissionContext.empty());
    }

    /** Explanation alias with a name that reads naturally at call sites. */
    public static PermissionExplanation check(Subject subject, String node,
                                              PermissionContext context) {
        return explain(subject, node, context);
    }

    public static PermissionExplanation check(Subject subject, String node) {
        return explain(subject, node);
    }

    public static boolean has(ServerPlayer player, String node) {
        return has(player, node, context(player.level()));
    }

    public static boolean has(ServerPlayer player, String node, PermissionContext context) {
        return has(subject(player), node, context);
    }

    public static PermissionExplanation check(ServerPlayer player, String node) {
        return check(player, node, context(player.level()));
    }

    public static PermissionExplanation check(ServerPlayer player, String node,
                                              PermissionContext context) {
        return explain(subject(player), node, context);
    }

    /**
     * Checks a command source. A player source is checked as that user; console
     * and command blocks are checked as {@link #CONSOLE}, so the default group
     * still applies to them.
     */
    public static boolean has(CommandSourceStack source, String node) {
        return has(source, node, context(source.getLevel()));
    }

    public static boolean has(CommandSourceStack source, String node,
                              PermissionContext context) {
        return has(subject(source), node, context);
    }

    public static PermissionExplanation check(CommandSourceStack source, String node) {
        return check(source, node, context(source.getLevel()));
    }

    public static PermissionExplanation check(CommandSourceStack source, String node,
                                              PermissionContext context) {
        return explain(subject(source), node, context);
    }

    /** The subject for a player, using the UUID as identity and profile name for display. */
    public static Subject subject(ServerPlayer player) {
        return Subject.user(player.getUUID(), player.getScoreboardName());
    }

    /** The subject for a command source; console sources use {@link #CONSOLE}. */
    public static Subject subject(CommandSourceStack source) {
        final ServerPlayer player = source.getPlayer();
        return player == null ? CONSOLE : subject(player);
    }

    /** A context containing only the dimension id of a level. */
    public static PermissionContext context(Level level) {
        if (level == null) {
            return PermissionContext.empty();
        }
        return PermissionContext.dimension(level.dimension().identifier().toString());
    }
}
