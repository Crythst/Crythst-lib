package io.mikaple.crythst.api.perm;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Persistent direct permissions and group memberships for one player.
 *
 * <p>The UUID is the identity. The name is optional and is used to resolve
 * offline players from {@code /perm}.</p>
 */
public record UserData(UUID uuid, @Nullable String name,
                       List<PermissionEntry> nodes, List<String> parents) {
    private static final Comparator<PermissionEntry> NODE_ORDER =
            Comparator.comparing(PermissionEntry::node)
                    .thenComparing(entry -> entry.context().describe())
                    .thenComparing(PermissionEntry::allow);

    public UserData {
        uuid = Objects.requireNonNull(uuid, "uuid");
        name = cleanName(name);
        nodes = normaliseNodes(nodes);
        parents = normaliseParents(parents);
    }

    public UserData(UUID uuid) {
        this(uuid, null, List.of(), List.of());
    }

    public UserData(UUID uuid, @Nullable String name) {
        this(uuid, name, List.of(), List.of());
    }

    public UserData withName(@Nullable String name) {
        return new UserData(uuid, name, nodes, parents);
    }

    /** Returns a copy with the entry added, replacing any entry with the same node and context. */
    public UserData withNode(PermissionEntry entry) {
        Objects.requireNonNull(entry, "entry");
        final List<PermissionEntry> updated = new ArrayList<>(nodes);
        updated.removeIf(existing -> existing.node().equals(entry.node())
                && existing.context().equals(entry.context()));
        updated.add(entry);
        return new UserData(uuid, name, updated, parents);
    }

    /** Removes every entry for one exact node string. */
    public UserData withoutNode(String node) {
        final String normalised = NodePattern.normalise(node);
        final List<PermissionEntry> updated = new ArrayList<>(nodes);
        updated.removeIf(entry -> entry.node().equals(normalised));
        return new UserData(uuid, name, updated, parents);
    }

    public UserData withParent(String parent) {
        final List<String> updated = new ArrayList<>(parents);
        updated.add(Subject.normaliseGroupName(parent));
        return new UserData(uuid, name, nodes, updated);
    }

    public UserData withoutParent(String parent) {
        final String normalised = Subject.normaliseGroupName(parent);
        final List<String> updated = new ArrayList<>(parents);
        updated.removeIf(existing -> existing.equals(normalised));
        return new UserData(uuid, name, nodes, updated);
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

    private static @Nullable String cleanName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        final String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
