package io.mikaple.crythst.integration.minecraft.worldgen;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.worldgen.SimpleWorldGenerator;
import io.mikaple.crythst.api.worldgen.WorldGenRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Opt-in activation of Crythst's custom chunk generator.
 *
 * <p>When the {@code worldgen} module is enabled this registers:</p>
 * <ul>
 *   <li>the built-in {@code crythst:simple} factory in {@link WorldGenRegistry};</li>
 *   <li>the {@code crythst:simple} chunk generator codec in
 *       {@code Registries.CHUNK_GENERATOR}.</li>
 * </ul>
 *
 * <p>Both registration steps are idempotent. When the module is disabled the
 * codec is not installed, so a datapack referencing {@code crythst:simple}
 * fails with the usual unknown-registry-entry error instead of loading a
 * partially available generator.</p>
 */
public final class WorldGenModule {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private WorldGenModule() {
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }

        try {
            WorldGenRegistry.registerIfAbsent(SimpleWorldGenerator.DEFAULT_ID,
                    SimpleWorldGenerator.FACTORY);
            if (!BuiltInRegistries.CHUNK_GENERATOR.containsKey(CrythstChunkGenerator.ID)) {
                Registry.register(BuiltInRegistries.CHUNK_GENERATOR,
                        CrythstChunkGenerator.ID, CrythstChunkGenerator.CODEC);
            }
        } catch (RuntimeException failure) {
            REGISTERED.set(false);
            throw failure;
        }

        Crythst.LOGGER.info("Crythst worldgen module registered: {} (generator {})",
                CrythstChunkGenerator.ID, SimpleWorldGenerator.DEFAULT_ID);
    }

    /** Visible for diagnostics and tests. */
    public static boolean registered() {
        return REGISTERED.get();
    }
}
