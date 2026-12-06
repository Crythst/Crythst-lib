package io.mikaple.crythst.integration.minecraft.world;

import com.mojang.brigadier.CommandDispatcher;
import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.world.WorldEditBackend;
import io.mikaple.crythst.api.world.WorldEditBackends;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Opt-in wiring for the world runtime.
 *
 * <p>The coordinator should call {@link #register()} once from the common
 * initializer and {@link #registerCommands(CommandDispatcher,
 * CommandBuildContext, Commands.CommandSelection)} from the existing command
 * registration callback. This class deliberately does not edit
 * {@code CrythstFabric}, {@code CrythstCommand} or any mixin configuration.</p>
 *
 * <p>{@link #register()} is idempotent. It discovers and logs the active world
 * edit backend, registers the end-of-level region tick hook, evicts runtime
 * caches on level unload and clears them on server stop.</p>
 */
public final class WorldModule {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private WorldModule() {
    }

    /** Idempotent lifecycle registration. Does not register commands. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }

        WorldEditBackends.discover();
        final WorldEditBackend backend = WorldEditBackends.active();
        Crythst.LOGGER.info("Crythst world edit backend: {} ({}){}",
                backend.id(), backend.description(),
                WorldEditBackends.isFallback(backend) ? " [vanilla fallback]" : "");

        RegionTickService.register();
        RegionGlassMarkerService.register();
        io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder
                .register();

        ServerLevelEvents.LOAD.register((server, level) -> {
            if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
                return;
            }
            try {
                final int count = WorldRuntime.get(level).regions().size();
                if (count > 0) {
                    Crythst.LOGGER.info("Loaded {} Crythst world region(s) in {}",
                            count, level.dimension().identifier());
                }
            } catch (RuntimeException error) {
                Crythst.LOGGER.error("Could not load Crythst world regions for {}",
                        level.dimension().identifier(), error);
            }
        });
        ServerLevelEvents.UNLOAD.register((server, level) -> WorldRuntime.evict(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> WorldRuntime.clearCache());

        Crythst.LOGGER.info("Crythst world module registered");
    }

    /** Registers {@code /crythstworld} and its {@code /world} alias. */
    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher,
                                        CommandBuildContext buildContext,
                                        Commands.CommandSelection selection) {
        WorldCommand.register(dispatcher, buildContext, selection);
        RegionTickCommand.register(dispatcher, buildContext, selection);
    }

    /** Visible for diagnostics and tests. */
    public static boolean registered() {
        return REGISTERED.get();
    }
}
