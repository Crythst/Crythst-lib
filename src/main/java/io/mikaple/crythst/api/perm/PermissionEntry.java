package io.mikaple.crythst.api.perm;

/**
 * One allow or deny node on a user or a group.
 *
 * <p>A node may be exact ({@code crythst.world.fill}) or use the {@code *}
 * wildcard ({@code crythst.world.*}). An optional {@link PermissionContext}
 * restricts the entry to matching dimensions, worlds or regions.</p>
 *
 * <p>Within one source (a user's direct nodes or one group's nodes), an exact
 * node beats a wildcard and a deny beats an allow when both have the same
 * specificity. Direct nodes beat inherited nodes at the model level.</p>
 */
public record PermissionEntry(String node, boolean allow, PermissionContext context) {
    public PermissionEntry {
        node = NodePattern.normalise(node);
        context = context == null ? PermissionContext.empty() : context;
    }

    public PermissionEntry(String node, boolean allow) {
        this(node, allow, PermissionContext.empty());
    }

    /** Whether this entry's context requirements are met by the query. */
    public boolean appliesTo(PermissionContext query) {
        return context.matches(query);
    }

    /** Higher numbers are more specific. See {@link NodePattern#specificity}. */
    public int specificity() {
        return NodePattern.specificity(node);
    }
}
