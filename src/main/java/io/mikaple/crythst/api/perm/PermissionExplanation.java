package io.mikaple.crythst.api.perm;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Locale;

/**
 * Result of permission evaluation, including the matching source path.
 *
 * <p>{@link #winner()} is the entry that decided the result. {@link #considered()}
 * contains every matching entry from every source, ordered from nearest to
 * farthest source and then from most to least specific, which makes
 * {@code /perm check} and log diagnostics useful without changing the rule
 * engine.</p>
 */
public record PermissionExplanation(Subject subject, String node, PermissionContext context,
                                    boolean allowed, @Nullable PermissionTrace winner,
                                    List<PermissionTrace> considered) {
    public PermissionExplanation {
        node = NodePattern.normalise(node);
        context = context == null ? PermissionContext.empty() : context;
        considered = considered == null ? List.of() : List.copyOf(considered);
    }

    /** Short single-line explanation suitable for a command response. */
    public String describe() {
        final String head = (allowed ? "ALLOW " : "DENY ")
                + node
                + " for " + subject.kind().name().toLowerCase(Locale.ROOT) + ":" + subject.id()
                + " in " + context.describe();
        if (winner == null) {
            return head + " (default deny; no matching node)";
        }
        return head + " via " + winner.source()
                + " depth=" + winner.depth()
                + " pattern=" + winner.entry().node();
    }

    /** Alias for {@link #considered()} that reads naturally in diagnostics code. */
    public List<PermissionTrace> sourcePath() {
        return considered;
    }
}
