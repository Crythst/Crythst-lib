package io.mikaple.crythst.integration.minecraft.perm;

import io.mikaple.crythst.Crythst;
import net.fabricmc.fabric.api.command.v2.ArgumentTypeRegistry;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.resources.Identifier;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.perm.PermissionModel;
import io.mikaple.crythst.api.perm.PermissionService;
import io.mikaple.crythst.api.perm.Perms;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.server.MinecraftServer;

import java.io.IOException;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server lifecycle wiring for the permission module.
 *
 * <p>Add {@code PermModule.register()} to {@code CrythstFabric.onInitialize()}
 * and register {@link PermCommand#registerCommands} with the Fabric command
 * callback. This class intentionally does not edit {@code CrythstFabric}; the
 * common entrypoint can be wired later without touching the permission
 * model.</p>
 *
 * <p>Data is loaded once at server start and saved before vanilla writes the
 * world, on shutdown, and after every {@code /perm} mutation. The storage file
 * is {@code <world>/crythst/permissions.json}.</p>
 */
public final class PermModule {
    private static final AtomicBoolean ARGUMENT_REGISTERED = new AtomicBoolean();
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final PermissionManager MANAGER =
            new PermissionManager(PermissionModel.defaults());

    static {
        // Make the facade usable even before the server lifecycle runs, with a
        // deny-all default model.
        Perms.install(MANAGER);
    }

    private PermModule() {
    }

    /**
     * Registers the argument-type metadata for the wildcard permission node.
     *
     * <p>This is deliberately independent of module activation: a client only
     * has to understand the argument type to deserialize a command tree sent by
     * a server that enabled the permission module. It may be called from the
     * common initializer on both sides and is idempotent.</p>
     */
    public static void registerArgumentType() {
        if (!ARGUMENT_REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ArgumentTypeRegistry.registerArgumentType(
                Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "permission_node"),
                PermissionNodeArgument.class,
                PermissionNodeArgument.serializer());
        if (!ArgumentTypeInfos.isClassRecognized(PermissionNodeArgument.class)) {
            throw new IllegalStateException(
                    "Crythst could not register the /perm permission-node argument type");
        }
    }

    /** Idempotent registration on the Fabric server lifecycle. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        registerArgumentType();
        ServerLifecycleEvents.SERVER_STARTED.register(PermModule::load);
        ServerLifecycleEvents.BEFORE_SAVE.register((server, flush, force) -> save(server));
        ServerLifecycleEvents.SERVER_STOPPING.register(PermModule::save);
        Crythst.LOGGER.info("Crythst permissions registered (file: <world>/crythst/{})",
                PermissionStorage.FILE_NAME);
    }

    public static PermissionManager manager() {
        return MANAGER;
    }

    /** The live query service installed into {@link Perms}. */
    public static PermissionService service() {
        return MANAGER;
    }

    /** Loads (or reloads) the permission file for a server. */
    public static void load(MinecraftServer server) {
        if (!CrythstModules.isEnabled(CrythstModule.PERMISSION)) {
            return;
        }
        final Path path = PermissionStorage.file(server);
        try {
            final PermissionModel model = PermissionStorage.load(path);
            MANAGER.replace(model);
            Perms.install(MANAGER);
            Crythst.LOGGER.info("Loaded Crythst permissions from {} ({} users, {} groups)",
                    path, model.users().size(), model.groups().size());
        } catch (RuntimeException error) {
            Crythst.LOGGER.error("Could not load Crythst permissions from {}", path, error);
        }
    }

    /** Reloads the file, discarding unsaved in-memory changes. */
    public static void reload(MinecraftServer server) {
        load(server);
    }

    /** Saves the current model for a server. */
    public static void save(MinecraftServer server) {
        if (!CrythstModules.isEnabled(CrythstModule.PERMISSION)) {
            return;
        }
        final Path path = PermissionStorage.file(server);
        try {
            PermissionStorage.save(path, MANAGER.model());
        } catch (IOException | RuntimeException error) {
            Crythst.LOGGER.error("Could not save Crythst permissions to {}", path, error);
        }
    }

    /** The permission file used by a server. */
    public static Path storagePath(MinecraftServer server) {
        return PermissionStorage.file(server);
    }
}
