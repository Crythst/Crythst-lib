package io.mikaple.crythst.api.worldgen;

import net.minecraft.world.level.block.state.BlockState;

/**
 * Optional companion interface for generators that can answer terrain-height
 * and block-column queries without generating a whole chunk.
 *
 * <p>{@code ChunkGenerator#getBaseHeight} and {@code getBaseColumn} are used by
 * vanilla for structure placement, heightmaps and spawn logic. Generators that
 * implement this interface provide exact answers; otherwise Crythst falls back
 * to a simple profile derived from the generator settings.</p>
 *
 * <p>All coordinates are absolute world block coordinates.</p>
 */
public interface WorldGenTerrainSampler {
    /** Y of the topmost solid block in this column. */
    int surfaceHeightAt(long seed, int blockX, int blockZ);

    /**
     * Block expected at the given position. Callers ignore positions outside
     * the generator's own vertical range; implementations should still return
     * a sensible value for any Y.
     */
    BlockState blockAt(long seed, int blockX, int blockZ, int blockY);
}
