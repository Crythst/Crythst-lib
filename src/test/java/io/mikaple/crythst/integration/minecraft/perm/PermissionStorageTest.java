package io.mikaple.crythst.integration.minecraft.perm;

import io.mikaple.crythst.api.perm.GroupData;
import io.mikaple.crythst.api.perm.PermissionContext;
import io.mikaple.crythst.api.perm.PermissionEntry;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.UserData;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PermissionStorageTest {
    @TempDir
    Path tempDir;

    @Test
    void roundTripsUsersGroupsParentsNodesAndContexts() throws Exception {
        final UUID id = UUID.fromString("11111111-2222-3333-4444-555555555555");
        final PermissionContext overworld = PermissionContext.dimension("minecraft:overworld");
        final PermissionModel original = PermissionModel.builder()
                .group(new GroupData("default"))
                .group(new GroupData("builder", List.of("default"), List.of(
                        new PermissionEntry("crythst.world.*", true),
                        new PermissionEntry("crythst.world.region.create", false, overworld))))
                .user(new UserData(id, "Alice",
                        List.of(new PermissionEntry("crythst.blueprint.read", true)),
                        List.of("builder")))
                .build();
        final Path path = tempDir.resolve("world/crythst/permissions.json");

        PermissionStorage.save(path, original);

        assertTrue(Files.isRegularFile(path));
        final String json = Files.readString(path);
        assertTrue(json.contains("\"defaultGroup\": \"default\""));
        assertTrue(json.contains("\"builder\""));
        assertTrue(json.contains("\"parents\""));
        assertTrue(json.contains("\"context\""));

        final PermissionModel loaded = PermissionStorage.load(path);
        assertEquals(original.defaultGroup(), loaded.defaultGroup());
        assertEquals(original.groups(), loaded.groups());
        assertEquals(original.users(), loaded.users());
        assertEquals(overworld,
                loaded.groups().get("builder").nodes().stream()
                        .filter(entry -> entry.node().equals("crythst.world.region.create"))
                        .findFirst().orElseThrow().context());
    }

    @Test
    void savingAgainReplacesTheFileAndLeavesNoTemporaryFile() throws Exception {
        final Path path = tempDir.resolve("world/crythst/permissions.json");
        final UUID firstId = UUID.randomUUID();
        final UUID secondId = UUID.randomUUID();
        final PermissionModel first = PermissionModel.builder()
                .user(new UserData(firstId, "Alice", List.of(), List.of()))
                .build();
        final PermissionModel second = PermissionModel.builder()
                .user(new UserData(secondId, "Bob",
                        List.of(new PermissionEntry("crythst.world.fill", true)), List.of()))
                .build();

        PermissionStorage.save(path, first);
        final PermissionModel savedFirst = PermissionStorage.load(path);
        PermissionStorage.save(path, second);
        final PermissionModel savedSecond = PermissionStorage.load(path);

        assertNotEquals(savedFirst.users(), savedSecond.users());
        assertFalse(savedSecond.users().containsKey(firstId));
        assertTrue(savedSecond.users().containsKey(secondId));
        assertTrue(savedSecond.has(
                io.mikaple.crythst.api.perm.Subject.user(secondId, "Bob"),
                "crythst.world.fill", PermissionContext.empty()));

        try (Stream<Path> files = Files.list(path.getParent())) {
            assertTrue(files.noneMatch(file -> file.getFileName().toString().endsWith(".tmp")),
                    "atomic save must clean up its temporary file");
        }
    }

    @Test
    void missingFileReturnsADefaultModel() {
        final PermissionModel loaded = PermissionStorage.load(
                tempDir.resolve("does-not-exist/permissions.json"));

        assertTrue(loaded.users().isEmpty());
        assertEquals(PermissionModel.DEFAULT_GROUP, loaded.defaultGroup());
        assertTrue(loaded.groups().containsKey(PermissionModel.DEFAULT_GROUP));
    }

    @Test
    void corruptFileIsBackedUpAndDoesNotCrashTheLoad() throws Exception {
        final Path path = tempDir.resolve("world/crythst/permissions.json");
        Files.createDirectories(path.getParent());
        Files.writeString(path, "{ this is not json");

        final PermissionModel loaded = PermissionStorage.load(path);

        assertTrue(loaded.users().isEmpty());
        assertTrue(loaded.groups().containsKey(PermissionModel.DEFAULT_GROUP));
        assertFalse(Files.exists(path), "the unreadable file should be moved aside");
        assertTrue(Files.isRegularFile(path.resolveSibling("permissions.json.corrupt")));
    }
}
