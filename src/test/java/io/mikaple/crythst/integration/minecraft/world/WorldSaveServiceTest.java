package io.mikaple.crythst.integration.minecraft.world;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldSaveServiceTest {
    @TempDir
    Path root;

    @Test
    void saveNamesAreStrictDirectChildNames() {
        assertTrue(WorldSaveService.isValidSaveName("world"));
        assertTrue(WorldSaveService.isValidSaveName("world_2026-12-05"));
        assertFalse(WorldSaveService.isValidSaveName(""));
        assertFalse(WorldSaveService.isValidSaveName(" world"));
        assertFalse(WorldSaveService.isValidSaveName("../world"));
        assertFalse(WorldSaveService.isValidSaveName("a/b"));
        assertFalse(WorldSaveService.isValidSaveName(".."));
    }

    @Test
    void inactiveSaveCanBeDeletedOnlyWithConfirmation() throws IOException {
        final Path active = save("active");
        final Path old = save("old");
        Files.createDirectories(old.resolve("region"));
        Files.writeString(old.resolve("region/r.0.0.mca"), "chunk data");

        final var refused = WorldSaveService.deleteFrom(root, "old", "active", false);
        assertFalse(refused.deleted());
        assertTrue(Files.exists(old));

        final var missing = WorldSaveService.deleteFrom(root, "missing", "active", true);
        assertFalse(missing.deleted());

        final var deleted = WorldSaveService.deleteFrom(root, "old", "active", true);
        assertTrue(deleted.deleted(), deleted.message());
        assertFalse(Files.exists(old));
        assertTrue(Files.exists(active), "the running save must survive");
    }

    @Test
    void runningSaveAndTraversalAreRejected() throws IOException {
        final Path active = save("active");

        final var running = WorldSaveService.deleteFrom(root, "active", "active", true);
        assertFalse(running.deleted());
        assertTrue(Files.exists(active));

        final var traversal = WorldSaveService.deleteFrom(root, "../active", "active", true);
        assertFalse(traversal.deleted());
        assertTrue(Files.exists(active));
    }

    @Test
    void listingMarksTheActiveSaveAndIgnoresNonSaves() throws IOException {
        save("active");
        save("old");
        Files.createDirectories(root.resolve("not-a-save"));
        Files.writeString(root.resolve("not-a-save/readme.txt"), "x");
        Files.writeString(root.resolve("loose-file"), "x");

        final List<WorldSaveService.SaveInfo> saves =
                WorldSaveService.listFrom(root, "active");

        assertEquals(List.of("active", "old"), saves.stream()
                .map(WorldSaveService.SaveInfo::name).toList());
        assertTrue(saves.get(0).active());
        assertFalse(saves.get(1).active());
    }

    private Path save(String name) throws IOException {
        final Path path = root.resolve(name);
        Files.createDirectories(path);
        Files.writeString(path.resolve("level.dat"), "fake level");
        return path;
    }
}
