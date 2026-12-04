package io.mikaple.crythst.integration.minecraft.perm;

import io.mikaple.crythst.api.perm.GroupData;
import io.mikaple.crythst.api.perm.NodePattern;
import io.mikaple.crythst.api.perm.PermissionContext;
import io.mikaple.crythst.api.perm.PermissionEntry;
import io.mikaple.crythst.api.perm.PermissionExplanation;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.PermissionService;
import io.mikaple.crythst.api.perm.Subject;
import io.mikaple.crythst.api.perm.UserData;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;
import java.util.function.UnaryOperator;

/**
 * Server-side mutable owner of the current immutable {@link PermissionModel}.
 *
 * <p>Queries read a volatile snapshot and never lock. Mutations are
 * synchronized, build a fresh model and publish it in one assignment, so a
 * command run on the server thread can safely race a query from another
 * thread. New entries become visible only after the whole update is built.</p>
 */
public final class PermissionManager implements PermissionService {
    private volatile PermissionModel model;

    public PermissionManager(PermissionModel model) {
        this.model = Objects.requireNonNull(model, "model");
    }

    public PermissionModel model() {
        return model;
    }

    /** Replaces the snapshot, used by load/reload. */
    public void replace(PermissionModel newModel) {
        model = Objects.requireNonNull(newModel, "model");
    }

    @Override
    public boolean has(Subject subject, String node, PermissionContext context) {
        return model.has(subject, node, context);
    }

    @Override
    public PermissionExplanation explain(Subject subject, String node, PermissionContext context) {
        return model.explain(subject, node, context);
    }

    /** Applies a builder transformation atomically. */
    public synchronized PermissionModel update(UnaryOperator<PermissionModel.Builder> action) {
        Objects.requireNonNull(action, "action");
        final PermissionModel.Builder builder = model.toBuilder();
        final PermissionModel next = action.apply(builder).build();
        model = next;
        return next;
    }

    /**
     * Creates the user record if necessary and refreshes the stored name.
     * Future player-event code can call this when a player joins.
     */
    public synchronized UserData ensureUser(UUID uuid, @Nullable String name) {
        final PermissionModel next = update(builder -> {
            final UserData existing = builder.user(uuid).orElse(new UserData(uuid));
            builder.user(name == null ? existing : existing.withName(name));
            return builder;
        });
        return next.user(uuid).orElseThrow();
    }

    /** Sets a direct user node, replacing a previous entry with the same node and empty context. */
    public synchronized void setUserNode(UUID uuid, @Nullable String name,
                                         String node, boolean allow) {
        final PermissionEntry entry = new PermissionEntry(node, allow);
        update(builder -> {
            final UserData existing = builder.user(uuid).orElse(new UserData(uuid));
            final UserData named = name == null ? existing : existing.withName(name);
            builder.user(named.withNode(entry));
            return builder;
        });
    }

    /** Removes every direct user entry with this exact node. Returns whether one existed. */
    public synchronized boolean unsetUserNode(UUID uuid, String node) {
        final String wanted = NodePattern.normalise(node);
        final UserData user = model.user(uuid).orElse(null);
        if (user == null || user.nodes().stream().noneMatch(entry -> entry.node().equals(wanted))) {
            return false;
        }
        update(builder -> builder.user(user.withoutNode(wanted)));
        return true;
    }

    public synchronized void addUserParent(UUID uuid, @Nullable String name, String group) {
        final String parent = Subject.normaliseGroupName(group);
        update(builder -> {
            final UserData existing = builder.user(uuid).orElse(new UserData(uuid));
            final UserData named = name == null ? existing : existing.withName(name);
            builder.user(named.withParent(parent));
            return builder;
        });
    }

    public synchronized boolean removeUserParent(UUID uuid, String group) {
        final UserData user = model.user(uuid).orElse(null);
        if (user == null) {
            return false;
        }
        final String parent = Subject.normaliseGroupName(group);
        if (!user.parents().contains(parent)) {
            return false;
        }
        update(builder -> builder.user(user.withoutParent(parent)));
        return true;
    }

    /** Creates an empty group. Returns {@code false} when it already exists. */
    public synchronized boolean createGroup(String name) {
        final GroupData group = new GroupData(name);
        if (model.groups().containsKey(group.name())) {
            return false;
        }
        update(builder -> builder.group(group));
        return true;
    }

    /** Deletes a group and removes it from all membership lists. The default group cannot be deleted. */
    public synchronized boolean deleteGroup(String name) {
        final String normalised = Subject.normaliseGroupName(name);
        if (normalised.equals(model.defaultGroup()) || !model.groups().containsKey(normalised)) {
            return false;
        }
        update(builder -> builder.removeGroup(normalised));
        return true;
    }

    /** Sets a group node. Returns {@code false} when the group does not exist. */
    public synchronized boolean setGroupNode(String group, String node, boolean allow) {
        final String name = Subject.normaliseGroupName(group);
        final GroupData existing = model.groups().get(name);
        if (existing == null) {
            return false;
        }
        final PermissionEntry entry = new PermissionEntry(node, allow);
        update(builder -> builder.group(existing.withNode(entry)));
        return true;
    }

    /** Removes every group entry with this exact node. */
    public synchronized boolean unsetGroupNode(String group, String node) {
        final String name = Subject.normaliseGroupName(group);
        final GroupData existing = model.groups().get(name);
        if (existing == null) {
            return false;
        }
        final String wanted = NodePattern.normalise(node);
        if (existing.nodes().stream().noneMatch(entry -> entry.node().equals(wanted))) {
            return false;
        }
        update(builder -> builder.group(existing.withoutNode(wanted)));
        return true;
    }

    /** Adds a parent group. Cycles are allowed and handled safely by the model. */
    public synchronized boolean addGroupParent(String group, String parent) {
        final String name = Subject.normaliseGroupName(group);
        final String parentName = Subject.normaliseGroupName(parent);
        final GroupData existing = model.groups().get(name);
        if (existing == null) {
            return false;
        }
        update(builder -> builder.group(existing.withParent(parentName)));
        return true;
    }

    public synchronized boolean removeGroupParent(String group, String parent) {
        final String name = Subject.normaliseGroupName(group);
        final String parentName = Subject.normaliseGroupName(parent);
        final GroupData existing = model.groups().get(name);
        if (existing == null || !existing.parents().contains(parentName)) {
            return false;
        }
        update(builder -> builder.group(existing.withoutParent(parentName)));
        return true;
    }
}
