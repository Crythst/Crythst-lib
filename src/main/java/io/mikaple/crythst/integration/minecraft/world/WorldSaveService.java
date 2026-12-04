package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Lists and safely deletes inactive world-save folders.
 *
 * <p>The saves root is the parent of the running server's save folder, so this
 * works for both integrated-server {@code .minecraft/saves} layouts and
 * dedicated servers. A folder is considered a save only when it is a real
 * directory containing {@code level.dat}.</p>
 *
 * <p>Deletion is deliberately conservative:</p>
 * <ul>
 *   <li>the caller must pass {@code confirm=true};</li>
 *   <li>the name must exactly match a direct child save folder (no path
 *       separators, {@code .} or {@code ..});</li>
 *   <li>the running save folder is always rejected;</li>
 *   <li>symbolic links are rejected and the recursive delete never follows
 *       links.</li>
 * </ul>
 *
 * <p>This is a synchronous server-thread operation. It is intended for
 * administrative commands, not for background tasks.</p>
 */
public final class WorldSaveService {
    private WorldSaveService() {
    }

    /** One discoverable save folder. */
    public record SaveInfo(String name, Path path, long sizeBytes,
                           long lastModifiedEpochMillis, boolean active) {
        public SaveInfo {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(path, "path");
        }
    }

    /** Outcome of a deletion request. */
    public record DeletionResult(boolean deleted, String name, Path path, long freedBytes,
                                 String message) {
        public DeletionResult {
            name = name == null ? "" : name;
            message = message == null ? "" : message;
        }
    }

    /** Lists saves next to the running world. */
    public static List<SaveInfo> list(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        final Path root = savesRoot(server);
        return listFrom(root, activeSaveName(server));
    }

    /** Exact name of the currently running save folder. */
    public static String activeSaveName(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).getFileName().toString();
    }

    /** Parent directory that contains the running save and its siblings. */
    public static Path savesRoot(MinecraftServer server) {
        final Path active = server.getWorldPath(LevelResource.ROOT)
                .toAbsolutePath().normalize();
        final Path parent = active.getParent();
        if (parent == null) {
            throw new IllegalStateException("world save has no parent directory: " + active);
        }
        return parent;
    }

    /**
     * Deletes an inactive save after an exact-name and confirmation check.
     * Never deletes the running save.
     */
    public static DeletionResult delete(MinecraftServer server, String name, boolean confirm) {
        Objects.requireNonNull(server, "server");
        return deleteFrom(savesRoot(server), name, activeSaveName(server), confirm);
    }

    /**
     * Testable deletion core. {@code savesRoot} must contain {@code name} as a
     * direct child; {@code activeName} is the running save folder name.
     */
    public static DeletionResult deleteFrom(Path savesRoot, String name,
                                            String activeName, boolean confirm) {
        Objects.requireNonNull(savesRoot, "savesRoot");
        if (!confirm) {
            return failure(name, savesRoot, "confirmation flag is required");
        }
        if (!isValidSaveName(name)) {
            return failure(name, savesRoot, "invalid save name");
        }
        if (name.equals(activeName)) {
            return failure(name, savesRoot, "refusing to delete the running world");
        }

        final Path root = savesRoot.toAbsolutePath().normalize();
        final Path target = root.resolve(name).normalize();
        if (!root.equals(target.getParent())) {
            return failure(name, target, "save path escapes the saves directory");
        }
        if (Files.isSymbolicLink(target)) {
            return failure(name, target, "refusing to delete a symbolic link");
        }
        if (!Files.isDirectory(target, LinkOption.NOFOLLOW_LINKS)) {
            return failure(name, target, "save folder does not exist");
        }
        if (!Files.isRegularFile(target.resolve("level.dat"), LinkOption.NOFOLLOW_LINKS)) {
            return failure(name, target, "folder is not a world save (no level.dat)");
        }
        try {
            if (activeName != null
                    && Files.exists(root.resolve(activeName))
                    && Files.isSameFile(target, root.resolve(activeName))) {
                return failure(name, target, "refusing to delete the running world");
            }
        } catch (IOException ignored) {
            // Fall back to the name check above.
        }

        final long bytes = directorySize(target);
        try {
            deleteTree(target);
            return new DeletionResult(true, name, target, bytes,
                    "deleted save '" + name + "' (" + bytes + " bytes)");
        } catch (IOException | SecurityException error) {
            Crythst.LOGGER.error("Could not delete world save {} at {}", name, target, error);
            return failure(name, target, "delete failed: " + error.getMessage());
        }
    }

    /**
     * Exact, separator-free child name check. This deliberately rejects
     * absolute paths and traversal components.
     */
    public static boolean isValidSaveName(String name) {
        if (name == null || name.isBlank() || !name.equals(name.trim())) {
            return false;
        }
        if (name.equals(".") || name.equals("..")) {
            return false;
        }
        return name.indexOf('/') < 0 && name.indexOf('\\') < 0
                && name.indexOf(':') < 0 && name.indexOf('\0') < 0;
    }

    /** Lists saves under an arbitrary root; used by commands and tests. */
    public static List<SaveInfo> listFrom(Path savesRoot, String activeName) {
        Objects.requireNonNull(savesRoot, "savesRoot");
        final Path root = savesRoot.toAbsolutePath().normalize();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) {
            return List.of();
        }
        final List<SaveInfo> result = new ArrayList<>();
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(root)) {
            for (Path path : stream) {
                if (Files.isSymbolicLink(path)
                        || !Files.isDirectory(path, LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                if (!Files.isRegularFile(path.resolve("level.dat"),
                        LinkOption.NOFOLLOW_LINKS)) {
                    continue;
                }
                final String name = path.getFileName().toString();
                final long modified;
                try {
                    modified = Files.getLastModifiedTime(path,
                            LinkOption.NOFOLLOW_LINKS).toMillis();
                } catch (IOException ignored) {
                    // Keep the entry; size and timestamp are best effort.
                    result.add(new SaveInfo(name, path, directorySize(path), -1L,
                            name.equals(activeName)));
                    continue;
                }
                result.add(new SaveInfo(name, path, directorySize(path), modified,
                        name.equals(activeName)));
            }
        } catch (IOException | SecurityException error) {
            Crythst.LOGGER.warn("Could not list world saves in {}", root, error);
            return List.of();
        }
        result.sort(Comparator.comparing(SaveInfo::name));
        return List.copyOf(result);
    }

    private static DeletionResult failure(String name, Path path, String message) {
        return new DeletionResult(false, name, path, 0L, message);
    }

    private static long directorySize(Path directory) {
        try (Stream<Path> stream = Files.walk(directory)) {
            return stream.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
                    .mapToLong(path -> {
                        try {
                            return Files.size(path);
                        } catch (IOException ignored) {
                            return 0L;
                        }
                    })
                    .sum();
        } catch (IOException | SecurityException ignored) {
            return 0L;
        }
    }

    private static void deleteTree(Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs)
                    throws IOException {
                Files.deleteIfExists(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path dir, IOException error)
                    throws IOException {
                if (error != null) {
                    throw error;
                }
                Files.deleteIfExists(dir);
                return FileVisitResult.CONTINUE;
            }
        });
    }
}
