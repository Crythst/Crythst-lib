package io.mikaple.crythst.api.perm;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Persistent nodes and parent groups for one group.
 *
 * <p>Group names are stable and lower-case. Parent order is sorted so
 * inheritance and explain output are deterministic; cycles are allowed in the
 * data model and are handled safely by {@link PermissionModel}.</p>
 */
public record GroupData(String name, List<String> parents, List<PermissionEntry> nodes) {
    private static final Comparator<PermissionEntry> NODE_ORDER =
            Comparator.comparing(PermissionEntry::node)
                    .thenComparing(entry -> entry.context().describe())
                    .thenComparing(PermissionEntry::allow);

    public GroupData {
        name = Subject.normaliseGroupName(name);
        parents = normaliseParents(parents);
        nodes = normaliseNodes(nodes);
    }

    public GroupData(String name) {
        this(name, List.of(), List.of());
    }

    public GroupData withNode(PermissionEntry entry) {
        Objects.requireNonNull(entry, "entry");
        final List<PermissionEntry> updated = new ArrayList<>(nodes);
        updated.removeIf(existing -> existing.node().equals(entry.node())
                && existing.context().equals(entry.context()));
        updated.add(entry);
        return new GroupData(name, parents, updated);
    }

    /** Removes every entry for one exact node string. */
    public GroupData withoutNode(String node) {
        final String normalised = NodePattern.normalise(node);
        final List<PermissionEntry> updated = new ArrayList<>(nodes);
        updated.removeIf(entry -> entry.node().equals(normalised));
        return new GroupData(name, parents, updated);
    }

    public GroupData withParent(String parent) {
        final List<String> updated = new ArrayList<>(parents);
        updated.add(Subject.normaliseGroupName(parent));
        return new GroupData(name, updated, nodes);
    }

    public GroupData withoutParent(String parent) {
        final String normalised = Subject.normaliseGroupName(parent);
        final List<String> updated = new ArrayList<>(parents);
        updated.removeIf(existing -> existing.equals(normalised));
        return new GroupData(name, updated, nodes);
    }

    private static List<PermissionEntry> normaliseNodes(@Nullable List<PermissionEntry> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        final List<PermissionEntry> sorted = new ArrayList<>(nodes.size());
        for (PermissionEntry entry : nodes) {
            if (entry != null) {
                sorted.add(entry);
            }
        }
        sorted.sort(NODE_ORDER);
        return List.copyOf(sorted);
    }

    private static List<String> normaliseParents(@Nullable List<String> parents) {
        if (parents == null || parents.isEmpty()) {
            return List.of();
        }
        return parents.stream()
                .filter(Objects::nonNull)
                .map(Subject::normaliseGroupName)
                .distinct()
                .sorted()
                .toList();
    }
}
