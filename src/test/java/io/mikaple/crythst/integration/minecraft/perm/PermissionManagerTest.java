package io.mikaple.crythst.integration.minecraft.perm;

import io.mikaple.crythst.api.perm.PermissionContext;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.Subject;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionManagerTest {
    @Test
    void mutationsPublishFreshSnapshotsAndDeletingAGroupCleansReferences() {
        final PermissionManager manager = new PermissionManager(PermissionModel.defaults());
        final UUID id = UUID.randomUUID();
        final Subject alice = Subject.user(id, "Alice");

        assertTrue(manager.createGroup("builder"));
        assertFalse(manager.createGroup("builder"));
        assertTrue(manager.setGroupNode("builder", "crythst.world.*", true));
        assertFalse(manager.setGroupNode("missing", "crythst.world.fill", true));

        manager.ensureUser(id, "Alice");
        manager.addUserParent(id, "Alice", "builder");
        assertTrue(manager.has(alice, "crythst.world.fill", PermissionContext.empty()));

        manager.setUserNode(id, "Alice", "crythst.world.region.create", false);
        assertFalse(manager.has(alice, "crythst.world.region.create", PermissionContext.empty()));
        assertTrue(manager.unsetUserNode(id, "crythst.world.region.create"));
        assertFalse(manager.unsetUserNode(id, "crythst.world.region.create"));
        assertTrue(manager.has(alice, "crythst.world.region.create", PermissionContext.empty()));

        assertTrue(manager.deleteGroup("builder"));
        assertFalse(manager.has(alice, "crythst.world.fill", PermissionContext.empty()));
        assertTrue(manager.model().user(id).orElseThrow().parents().isEmpty());
        assertTrue(manager.model().groups().containsKey(PermissionModel.DEFAULT_GROUP));
        assertFalse(manager.deleteGroup(PermissionModel.DEFAULT_GROUP),
                "the default group must never be deleted");
    }

    @Test
    void removingAnAbsentParentOrNodeIsReportedAsNoChange() {
        final PermissionManager manager = new PermissionManager(PermissionModel.defaults());
        final UUID id = UUID.randomUUID();
        manager.ensureUser(id, "Alice");

        assertFalse(manager.removeUserParent(id, "missing"));
        assertFalse(manager.unsetUserNode(id, "crythst.world.fill"));
        assertFalse(manager.removeGroupParent("missing", "default"));
    }
}
