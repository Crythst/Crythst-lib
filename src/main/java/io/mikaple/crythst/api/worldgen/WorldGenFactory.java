package io.mikaple.crythst.api.worldgen;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.BiomeSource;

/**
 * Creates a {@link WorldGenerator} from a serialized registry id, settings,
 * biome source and level seed.
 *
 * <p>Factories are invoked lazily by the chunk generator, once the level seed
 * is known. A factory must be deterministic for a given seed and settings and
 * should not retain mutable chunk state.</p>
 */
@FunctionalInterface
public interface WorldGenFactory {
    WorldGenerator create(Identifier id,
                          WorldGenSettings settings,
                          BiomeSource biomeSource,
                          long seed);
}
