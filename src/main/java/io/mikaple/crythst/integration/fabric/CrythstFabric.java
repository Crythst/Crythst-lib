package io.mikaple.crythst.integration.fabric;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.config.CrythstConfig;
import io.mikaple.crythst.integration.minecraft.MinecraftPhysics;
import io.mikaple.crythst.integration.minecraft.buoyancy.BuoyancyManager;
import io.mikaple.crythst.integration.minecraft.interaction.StructureInteractionEvents;
import io.mikaple.crythst.integration.minecraft.mass.BlockMassReload;
import io.mikaple.crythst.integration.minecraft.perm.PermCommand;
import io.mikaple.crythst.integration.minecraft.perm.PermModule;
import io.mikaple.crythst.integration.minecraft.playerevent.PlayerEventModule;
import io.mikaple.crythst.integration.minecraft.storage.StructurePersistence;
import io.mikaple.crythst.integration.minecraft.blueprint.BlueprintCommand;
import io.mikaple.crythst.integration.minecraft.world.WorldModule;
import io.mikaple.crythst.integration.minecraft.worldgen.WorldGenModule;
import io.mikaple.crythst.integration.create.CreateCompat;
import io.mikaple.crythst.integration.fabric.network.RegionTickSync;
import io.mikaple.crythst.integration.fabric.network.RegionMicroServerNetworking;
import io.mikaple.crythst.integration.fabric.network.StructureSync;
import io.mikaple.crythst.integration.fabric.network.BlockMicroServerNetworking;
import io.mikaple.crythst.physics.portal.PortalManager;
import io.mikaple.crythst.integration.minecraft.PhysicsTicker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Common Fabric entrypoint.
 */
public final class CrythstFabric implements ModInitializer {
    private static CrythstConfig config = new CrythstConfig();

    public static CrythstConfig config() {
        return config;
    }

    @Override
    public void onInitialize() {
        config = CrythstConfig.load(FabricLoader.getInstance().getConfigDir().resolve("crythst.json"));
        MinecraftPhysics.init(config);
        BlockMassReload.register();
        BuoyancyManager.register();
        StructureInteractionEvents.registerCommon();
        CrythstModules.install(CrythstModule.PLAYER_EVENTS, PlayerEventModule::register);
        CrythstModules.install(CrythstModule.PERMISSION, PermModule::register);
        CrythstModules.install(CrythstModule.WORLD_RUNTIME, WorldModule::register);
        CrythstModules.install(CrythstModule.WORLDGEN, WorldGenModule::register);
        // Blueprint parsing is stateless; activation only gates its commands.
        CrythstModules.install(CrythstModule.BLUEPRINT, () -> { });
        applyConfiguredModules();
        CrythstModules.initializeDefaults(FabricLoader.getInstance().isDevelopmentEnvironment()
                || Boolean.getBoolean("crythst.development"));
        StructurePersistence.register();
        CreateCompat.register();
        StructureSync.registerCommon();
        RegionTickSync.registerCommon();
        RegionMicroServerNetworking.register();
        BlockMicroServerNetworking.register();

        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> {
            CrythstCommand.register(dispatcher, buildContext, selection);
            if (CrythstModules.isEnabled(CrythstModule.PERMISSION)) {
                PermCommand.registerCommands(dispatcher, buildContext, selection);
            }
            if (CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
                WorldModule.registerCommands(dispatcher, buildContext, selection);
            }
            if (CrythstModules.isEnabled(CrythstModule.BLUEPRINT)) {
                BlueprintCommand.register(dispatcher, buildContext, selection);
            }
        });
        // Physics first: the portal teleport pass reads the poses/velocities
        // produced by the current physics tick and must run after it.
        PhysicsTicker.register();
        PortalManager.register();
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> MinecraftPhysics.closeAll());

        Crythst.LOGGER.info("Crythst initialised (backend available: {})", MinecraftPhysics.available());
    }

    /**
     * Requests modules from two opt-in sources before defaults are applied:
     * the {@code -Dcrythst.modules=world_runtime,...} system property and the
     * {@code /crythst/dev-modules.txt} classpath marker used by the dev jar.
     *
     * <p>This lets a development artifact enable a subset of optional modules
     * in a production launch without switching on every module.</p>
     */
    private static void applyConfiguredModules() {
        final Set<String> ids = new LinkedHashSet<>();
        final String property = System.getProperty("crythst.modules");
        if (property != null) {
            for (String part : property.split(",")) {
                ids.add(part);
            }
        }
        final URL marker = CrythstFabric.class.getResource("/crythst/dev-modules.txt");
        if (marker != null) {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(marker.openStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    final String trimmed = line.strip();
                    if (!trimmed.isEmpty() && !trimmed.startsWith("#")) {
                        ids.add(trimmed);
                    }
                }
            } catch (IOException error) {
                Crythst.LOGGER.warn("Could not read /crythst/dev-modules.txt", error);
            }
        }
        for (String id : ids) {
            final String trimmed = id == null ? "" : id.strip();
            if (trimmed.isEmpty()) {
                continue;
            }
            try {
                CrythstModules.enable(trimmed);
            } catch (IllegalArgumentException error) {
                Crythst.LOGGER.warn("Ignoring unknown Crythst module '{}'", trimmed);
            }
        }
    }
}
