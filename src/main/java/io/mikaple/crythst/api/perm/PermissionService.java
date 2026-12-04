package io.mikaple.crythst.api.perm;

import java.util.UUID;

/**
 * Read-only permission queries.
 *
 * <p>All methods are pure from the caller's point of view and may be called on
 * the server thread from command handling, gameplay events or world logic.
 * Mutations live in the storage module and publish a fresh immutable model.</p>
 *
 * <h2>Node naming</h2>
 *
 * <p>New modules should use dot-separated, lower-case names below the
 * {@code crythst} namespace. Existing conventions are:</p>
 *
 * <pre>
 * crythst.world.region.create
 * crythst.world.region.delete
 * crythst.world.fill
 * crythst.world.break
 * crythst.world.place
 * crythst.blueprint.read
 * crythst.blueprint.write
 * crythst.blueprint.spawn
 * crythst.event.listen
 * </pre>
 *
 * <p>A module that ships a new feature should add nodes under its own
 * namespace ({@code crythst.<module>.<action>}) and document them next to the
 * feature. Wildcards such as {@code crythst.world.*} or {@code crythst.*}
 * grant all matching nodes.</p>
 */
public interface PermissionService {
    /**
     * Returns whether {@code subject} has {@code node} in {@code context}.
     * Missing entries default to deny.
     */
    boolean has(Subject subject, String node, PermissionContext context);

    /** Context-free overload. */
    default boolean has(Subject subject, String node) {
        return has(subject, node, PermissionContext.empty());
    }

    /** Convenience overload for a user UUID. */
    default boolean has(UUID uuid, String node, PermissionContext context) {
        return has(Subject.user(uuid), node, context);
    }

    /** Explains the winning entry and every matching source. */
    PermissionExplanation explain(Subject subject, String node, PermissionContext context);

    /** Context-free overload. */
    default PermissionExplanation explain(Subject subject, String node) {
        return explain(subject, node, PermissionContext.empty());
    }
}
