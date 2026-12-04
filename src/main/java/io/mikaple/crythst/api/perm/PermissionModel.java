package io.mikaple.crythst.api.perm;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Immutable, queryable permission snapshot.
 *
 * <h2>Evaluation order</h2>
 *
 * <p>Evaluation is intentionally small enough to follow by hand:</p>
 *
 * <ol>
 *   <li>The subject's own nodes are checked first (depth 0).</li>
 *   <li>Parent groups are visited breadth-first in sorted name order. A group
 *       at depth 1 is a direct parent, depth 2 a grandparent, and so on.</li>
 *   <li>For users, the default group is the final fallback when it was not
 *       reached through an explicit parent link.</li>
 *   <li>At a given depth all matching entries from all sources are compared.
 *       The most specific node wins; an exact node beats a wildcard. If two
 *       entries are equally specific, deny wins. Remaining ties use node and
 *       source names so the result is deterministic.</li>
 *   <li>The nearest depth with a match decides. Direct entries therefore
 *       override inherited entries, and a nearer group overrides a farther
 *       one. Within the same depth an explicit deny beats a wildcard allow.</li>
 *   <li>No match means deny.</li>
 * </ol>
 *
 * <p>Group inheritance is cycle-safe: each group is visited at most once, so a
 * cycle such as {@code a -> b -> a} cannot loop or make the result depend on
 * traversal timing.</p>
 */
public final class PermissionModel implements PermissionService {
    public static final String DEFAULT_GROUP = "default";
    private static final int DEFAULT_DEPTH = Integer.MAX_VALUE;

    private static final Comparator<PermissionTrace> TRACE_ORDER =
            Comparator.comparingInt(PermissionTrace::depth)
                    .thenComparing((left, right) -> Integer.compare(
                            right.entry().specificity(), left.entry().specificity()))
                    .thenComparing(PermissionTrace::allow)
                    .thenComparing(trace -> trace.entry().node())
                    .thenComparing(PermissionTrace::source);

    private final Map<UUID, UserData> users;
    private final Map<String, GroupData> groups;
    private final String defaultGroup;

    private PermissionModel(Map<UUID, UserData> users,
                            Map<String, GroupData> groups,
                            String defaultGroup) {
        this.users = Collections.unmodifiableMap(new TreeMap<>(users));
        this.groups = Collections.unmodifiableMap(new TreeMap<>(groups));
        this.defaultGroup = defaultGroup;
    }

    /** A model containing only the empty default group. */
    public static PermissionModel defaults() {
        return builder().build();
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Mutable copy used by storage and command handling. */
    public Builder toBuilder() {
        final Builder builder = new Builder();
        builder.defaultGroup = defaultGroup;
        builder.users.putAll(users);
        builder.groups.putAll(groups);
        return builder;
    }

    public Map<UUID, UserData> users() {
        return users;
    }

    public Map<String, GroupData> groups() {
        return groups;
    }

    public String defaultGroup() {
        return defaultGroup;
    }

    public Optional<UserData> user(UUID uuid) {
        return Optional.ofNullable(users.get(uuid));
    }

    /** Case-insensitive lookup of a stored offline player name. */
    public Optional<UserData> userByName(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        final String wanted = name.trim();
        for (UserData user : users.values()) {
            if (user.name() != null && user.name().equalsIgnoreCase(wanted)) {
                return Optional.of(user);
            }
        }
        return Optional.empty();
    }

    public Optional<GroupData> group(String name) {
        if (name == null) {
            return Optional.empty();
        }
        final String normalised;
        try {
            normalised = Subject.normaliseGroupName(name);
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
        return Optional.ofNullable(groups.get(normalised));
    }

    @Override
    public boolean has(Subject subject, String node, PermissionContext context) {
        return explain(subject, node, context).allowed();
    }

    @Override
    public PermissionExplanation explain(Subject subject, String node, PermissionContext context) {
        Objects.requireNonNull(subject, "subject");
        final String wanted = NodePattern.normalise(node);
        final PermissionContext actual = context == null ? PermissionContext.empty() : context;
        final List<PermissionTrace> considered = new ArrayList<>();
        for (Source source : sources(subject)) {
            for (PermissionEntry entry : source.nodes()) {
                if (NodePattern.matches(entry.node(), wanted) && entry.appliesTo(actual)) {
                    considered.add(new PermissionTrace(source.owner(), source.depth(), entry));
                }
            }
        }
        considered.sort(TRACE_ORDER);
        final PermissionTrace winner = considered.isEmpty() ? null : considered.get(0);
        return new PermissionExplanation(subject, wanted, actual,
                winner != null && winner.allow(), winner, considered);
    }

    /**
     * Builds the ordered source path for one subject. Package-visible only so
     * tests can verify inheritance order when needed.
     */
    List<Source> sources(Subject subject) {
        final List<Source> result = new ArrayList<>();
        final Set<String> visited = new HashSet<>();
        final Deque<GroupVisit> queue = new ArrayDeque<>();
        final boolean isUser = subject instanceof Subject.User;

        if (subject instanceof Subject.User userSubject) {
            final UserData user = users.get(userSubject.uuid());
            final Subject owner = Subject.user(userSubject.uuid(),
                    user != null && user.name() != null ? user.name() : userSubject.name());
            result.add(new Source(owner, 0, user == null ? List.of() : user.nodes()));
            if (user != null) {
                for (String parent : user.parents()) {
                    queue.addLast(new GroupVisit(parent, 1));
                }
            }
        } else if (subject instanceof Subject.Group groupSubject) {
            visited.add(groupSubject.name());
            final GroupData group = groups.get(groupSubject.name());
            result.add(new Source(Subject.group(groupSubject.name()), 0,
                    group == null ? List.of() : group.nodes()));
            if (group != null) {
                for (String parent : group.parents()) {
                    queue.addLast(new GroupVisit(parent, 1));
                }
            }
        }

        while (!queue.isEmpty()) {
            final GroupVisit visit = queue.removeFirst();
            if (!visited.add(visit.name())) {
                continue;
            }
            final GroupData group = groups.get(visit.name());
            result.add(new Source(Subject.group(visit.name()), visit.depth(),
                    group == null ? List.of() : group.nodes()));
            if (group != null) {
                final int childDepth = visit.depth() == Integer.MAX_VALUE
                        ? Integer.MAX_VALUE
                        : visit.depth() + 1;
                for (String parent : group.parents()) {
                    queue.addLast(new GroupVisit(parent, childDepth));
                }
            }
        }

        // The default group is a fallback for users, not a replacement for an
        // explicit group. If the user already inherits it, that normal depth
        // wins; otherwise it comes after every explicitly reachable group.
        if (isUser && !visited.contains(defaultGroup)) {
            final GroupData fallback = groups.get(defaultGroup);
            result.add(new Source(Subject.group(defaultGroup), DEFAULT_DEPTH,
                    fallback == null ? List.of() : fallback.nodes()));
        }
        return result;
    }

    /** One owner in the evaluated inheritance path. */
    public record Source(Subject owner, int depth, List<PermissionEntry> nodes) {
        public Source {
            owner = Objects.requireNonNull(owner, "owner");
            nodes = nodes == null ? List.of() : List.copyOf(nodes);
        }
    }

    private record GroupVisit(String name, int depth) {
    }

    /** Mutable builder that produces a fresh immutable snapshot. */
    public static final class Builder {
        private final Map<UUID, UserData> users = new TreeMap<>();
        private final Map<String, GroupData> groups = new TreeMap<>();
        private String defaultGroup = DEFAULT_GROUP;

        private Builder() {
        }

        public Builder defaultGroup(String name) {
            this.defaultGroup = Subject.normaliseGroupName(name);
            return this;
        }

        public Builder user(UserData user) {
            Objects.requireNonNull(user, "user");
            users.put(user.uuid(), user);
            return this;
        }

        public Builder removeUser(UUID uuid) {
            users.remove(uuid);
            return this;
        }

        public Builder group(GroupData group) {
            Objects.requireNonNull(group, "group");
            groups.put(group.name(), group);
            return this;
        }

        /** Removes a group and strips it from every user and group parent list. */
        public Builder removeGroup(String name) {
            final String normalised = Subject.normaliseGroupName(name);
            groups.remove(normalised);
            for (Map.Entry<UUID, UserData> entry : new ArrayList<>(users.entrySet())) {
                final UserData user = entry.getValue();
                if (user.parents().contains(normalised)) {
                    users.put(entry.getKey(), user.withoutParent(normalised));
                }
            }
            for (Map.Entry<String, GroupData> entry : new ArrayList<>(groups.entrySet())) {
                final GroupData group = entry.getValue();
                if (group.parents().contains(normalised)) {
                    groups.put(entry.getKey(), group.withoutParent(normalised));
                }
            }
            return this;
        }

        public Optional<UserData> user(UUID uuid) {
            return Optional.ofNullable(users.get(uuid));
        }

        public Optional<GroupData> group(String name) {
            if (name == null) {
                return Optional.empty();
            }
            final String normalised;
            try {
                normalised = Subject.normaliseGroupName(name);
            } catch (RuntimeException ignored) {
                return Optional.empty();
            }
            return Optional.ofNullable(groups.get(normalised));
        }

        public Map<UUID, UserData> users() {
            return Collections.unmodifiableMap(users);
        }

        public Map<String, GroupData> groups() {
            return Collections.unmodifiableMap(groups);
        }

        public PermissionModel build() {
            final TreeMap<String, GroupData> builtGroups = new TreeMap<>(groups);
            builtGroups.putIfAbsent(defaultGroup, new GroupData(defaultGroup));
            return new PermissionModel(new TreeMap<>(users), builtGroups, defaultGroup);
        }
    }
}
