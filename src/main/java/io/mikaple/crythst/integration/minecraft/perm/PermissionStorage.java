package io.mikaple.crythst.integration.minecraft.perm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.perm.GroupData;
import io.mikaple.crythst.api.perm.PermissionContext;
import io.mikaple.crythst.api.perm.PermissionEntry;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.UserData;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.UUID;

/**
 * JSON persistence for the permission model.
 *
 * <p>The file lives at {@code <world>/crythst/permissions.json}. It is written
 * by creating a temporary file in the same directory and then moving it over
 * the target, so a crash cannot leave a half-written permission file. A load
 * failure is logged and the broken file is renamed to
 * {@code permissions.json.corrupt} before an empty model is returned.</p>
 *
 * <p>The on-disk shape is deliberately readable:</p>
 * <pre>{@code
 * {
 *   "version": 1,
 *   "defaultGroup": "default",
 *   "groups": {
 *     "builder": {
 *       "parents": ["default"],
 *       "nodes": [
 *         {"node": "crythst.world.*", "allow": true},
 *         {"node": "crythst.world.region.create", "allow": false,
 *          "context": {"dimension": "minecraft:the_nether"}}
 *       ]
 *     }
 *   },
 *   "users": {
 *     "uuid-here": {
 *       "name": "Steve",
 *       "parents": ["builder"],
 *       "nodes": [{"node": "crythst.blueprint.read", "allow": true}]
 *     }
 *   }
 * }
 * }</pre>
 */
public final class PermissionStorage {
    public static final String STORAGE_DIRECTORY = "crythst";
    public static final String FILE_NAME = "permissions.json";
    private static final String CORRUPT_SUFFIX = ".corrupt";
    private static final int VERSION = 1;
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private PermissionStorage() {
    }

    /** Resolves the permission file for a server's world directory. */
    public static Path file(MinecraftServer server) {
        Objects.requireNonNull(server, "server");
        return server.getWorldPath(LevelResource.ROOT)
                .resolve(STORAGE_DIRECTORY)
                .resolve(FILE_NAME);
    }

    /**
     * Loads a model from disk. Missing files return an empty model with the
     * default group. Invalid JSON is backed up and also returns defaults, so a
     * damaged file never prevents the server from starting.
     */
    public static PermissionModel load(Path path) {
        if (path == null || !Files.isRegularFile(path)) {
            return PermissionModel.defaults();
        }
        try (Reader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
            final FileData data = GSON.fromJson(reader, FileData.class);
            if (data == null) {
                return PermissionModel.defaults();
            }
            return fromData(data);
        } catch (IOException | RuntimeException error) {
            Crythst.LOGGER.warn("Could not read {}; starting with empty permissions: {}",
                    path, error.getMessage());
            Crythst.LOGGER.debug("Permission load failure details", error);
            backupCorrupt(path);
            return PermissionModel.defaults();
        }
    }

    /** Serialises and atomically replaces {@code path}. */
    public static void save(Path path, PermissionModel model) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(model, "model");
        final Path target = path.toAbsolutePath().normalize();
        final Path parent = target.getParent();
        if (parent == null) {
            throw new IOException("permission path has no parent directory: " + path);
        }
        Files.createDirectories(parent);
        final Path temp = Files.createTempFile(parent, FILE_NAME + ".", ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temp, StandardCharsets.UTF_8)) {
                GSON.toJson(toData(model), writer);
                writer.write('\n');
            }
            try {
                Files.move(temp, target,
                        StandardCopyOption.ATOMIC_MOVE,
                        StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    private static void backupCorrupt(Path path) {
        try {
            final Path backup = path.resolveSibling(path.getFileName() + CORRUPT_SUFFIX);
            Files.move(path, backup, StandardCopyOption.REPLACE_EXISTING);
            Crythst.LOGGER.warn("Moved unreadable permission file to {}", backup);
        } catch (IOException error) {
            Crythst.LOGGER.debug("Could not move unreadable permission file {}", path, error);
        }
    }

    private static FileData toData(PermissionModel model) {
        final FileData data = new FileData();
        data.version = VERSION;
        data.defaultGroup = model.defaultGroup();
        for (GroupData group : model.groups().values()) {
            final GroupDto dto = new GroupDto();
            dto.parents = new ArrayList<>(group.parents());
            dto.nodes = toNodeData(group.nodes());
            data.groups.put(group.name(), dto);
        }
        for (UserData user : model.users().values()) {
            final UserDto dto = new UserDto();
            dto.name = user.name();
            dto.parents = new ArrayList<>(user.parents());
            dto.nodes = toNodeData(user.nodes());
            data.users.put(user.uuid().toString(), dto);
        }
        return data;
    }

    private static List<NodeDto> toNodeData(List<PermissionEntry> entries) {
        final List<NodeDto> nodes = new ArrayList<>(entries.size());
        for (PermissionEntry entry : entries) {
            final NodeDto dto = new NodeDto();
            dto.node = entry.node();
            dto.allow = entry.allow();
            if (!entry.context().isEmpty()) {
                dto.context = new TreeMap<>(entry.context().values());
            }
            nodes.add(dto);
        }
        return nodes;
    }

    private static PermissionModel fromData(FileData data) {
        final PermissionModel.Builder builder = PermissionModel.builder();
        final String defaultGroup = data.defaultGroup == null || data.defaultGroup.isBlank()
                ? PermissionModel.DEFAULT_GROUP
                : data.defaultGroup;
        builder.defaultGroup(defaultGroup);

        if (data.groups != null) {
            for (Map.Entry<String, GroupDto> entry : data.groups.entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                try {
                    builder.group(new GroupData(entry.getKey(),
                            entry.getValue().parents, readNodes(entry.getValue().nodes)));
                } catch (RuntimeException error) {
                    Crythst.LOGGER.warn("Skipping invalid permission group '{}'", entry.getKey(), error);
                }
            }
        }

        if (data.users != null) {
            for (Map.Entry<String, UserDto> entry : data.users.entrySet()) {
                final UUID uuid = parseUuid(entry.getKey());
                if (uuid == null || entry.getValue() == null) {
                    Crythst.LOGGER.warn("Skipping permission user with invalid UUID '{}'", entry.getKey());
                    continue;
                }
                try {
                    builder.user(new UserData(uuid, entry.getValue().name,
                            readNodes(entry.getValue().nodes), entry.getValue().parents));
                } catch (RuntimeException error) {
                    Crythst.LOGGER.warn("Skipping invalid permission user '{}'", entry.getKey(), error);
                }
            }
        }
        return builder.build();
    }

    private static List<PermissionEntry> readNodes(List<NodeDto> nodes) {
        if (nodes == null || nodes.isEmpty()) {
            return List.of();
        }
        final List<PermissionEntry> result = new ArrayList<>(nodes.size());
        for (NodeDto node : nodes) {
            if (node == null || node.node == null) {
                continue;
            }
            try {
                result.add(new PermissionEntry(node.node, node.allow,
                        PermissionContext.of(node.context)));
            } catch (RuntimeException error) {
                Crythst.LOGGER.warn("Skipping invalid permission node '{}'", node.node, error);
            }
        }
        return result;
    }

    private static UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static final class FileData {
        int version = VERSION;
        String defaultGroup = PermissionModel.DEFAULT_GROUP;
        Map<String, GroupDto> groups = new TreeMap<>();
        Map<String, UserDto> users = new TreeMap<>();
    }

    private static final class GroupDto {
        List<String> parents = new ArrayList<>();
        List<NodeDto> nodes = new ArrayList<>();
    }

    private static final class UserDto {
        String name;
        List<String> parents = new ArrayList<>();
        List<NodeDto> nodes = new ArrayList<>();
    }

    private static final class NodeDto {
        String node;
        boolean allow;
        Map<String, String> context;
    }
}
