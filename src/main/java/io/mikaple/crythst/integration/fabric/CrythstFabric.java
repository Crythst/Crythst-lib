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
import io.mikaple.crythst.integration.fabric.network.StructureSync;
import io.mikaple.crythst.physics.portal.PortalManager;
import io.mikaple.crythst.integration.minecraft.PhysicsTicker;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;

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
        // Register command argument metadata on both sides regardless of module
        // activation so a client can deserialize command trees from a server
        // that enabled the permission module.
        PermModule.registerArgumentType();
        CrythstModules.install(CrythstModule.PLAYER_EVENTS, PlayerEventModule::register);
        CrythstModules.install(CrythstModule.PERMISSION, PermModule::register);
        CrythstModules.install(CrythstModule.WORLD_RUNTIME, WorldModule::register);
        CrythstModules.install(CrythstModule.WORLDGEN, WorldGenModule::register);
        // Blueprint parsing is stateless; activation only gates its commands.
        CrythstModules.install(CrythstModule.BLUEPRINT, () -> { });
        CrythstModules.initializeDefaults(FabricLoader.getInstance().isDevelopmentEnvironment());
        StructurePersistence.register();
        CreateCompat.register();
        StructureSync.registerCommon();
        RegionTickSync.registerCommon();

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
}
