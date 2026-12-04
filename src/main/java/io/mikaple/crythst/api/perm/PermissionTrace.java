package io.mikaple.crythst.api.perm;

import java.util.Locale;

/**
 * One matching entry considered during permission evaluation.
 *
 * @param owner subject that owns the entry
 * @param depth zero for direct entries, one for a direct parent group, and so
 *              on
 * @param entry the matching node
 */
public record PermissionTrace(Subject owner, int depth, PermissionEntry entry) {
    public boolean allow() {
        return entry.allow();
    }

    /** Stable source label such as {@code user:<uuid>} or {@code group:builder}. */
    public String source() {
        return owner.kind().name().toLowerCase(Locale.ROOT) + ":" + owner.id();
    }

    public String describe() {
        final String origin = depth == 0 ? "direct" : "depth " + depth;
        return (allow() ? "ALLOW " : "DENY ")
                + entry.node()
                + " from " + source()
                + " (" + origin + ", context " + entry.context().describe() + ")";
    }
}
