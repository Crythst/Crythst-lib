package io.mikaple.crythst.api.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Per-chunk world generation view passed to a {@link WorldGenerator}.
 *
 * <p>Horizontal coordinates are <strong>chunk-local</strong> in the range
 * {@code 0..15}; vertical coordinates are absolute world Y values. Use
 * {@link #minBlockX()} / {@link #minBlockZ()} (or {@link #chunkPos()}) when an
 * absolute position is needed.</p>
 *
 * <p>Implementations are created by Crythst for the chunk currently being
 * generated. A context is confined to one generation thread and is not
 * thread-safe.</p>
 */
public interface WorldGenContext {
    /** Level seed of the dimension being generated. */
    long seed();

    /** Chunk currently being generated. */
    ChunkPos chunkPos();

    /** Lowest writable Y of the chunk. */
    int minY();

    /** Highest writable Y of the chunk. */
    int maxY();

    /** Sea level configured for the dimension generator. */
    int seaLevel();

    /** Absolute X of local coordinate {@code 0}. */
    default int minBlockX() {
        return chunkPos().getMinBlockX();
    }

    /** Absolute Z of local coordinate {@code 0}. */
    default int minBlockZ() {
        return chunkPos().getMinBlockZ();
    }

    /**
     * Deterministic random source seeded from the level seed and chunk
     * position. Consuming values does not change terrain heights.
     */
    RandomSource random();

    /**
     * Surface height (the topmost solid block) of a column for this chunk.
     *
     * @param localX chunk-local X in {@code 0..15}
     * @param localZ chunk-local Z in {@code 0..15}
     */
    int heightAt(int localX, int localZ);

    /** Writes one block. Out-of-build-height Y values are ignored. */
    void setBlock(int localX, int y, int localZ, BlockState state);

    /**
     * Fills an inclusive box. Bounds may be supplied in any order; local X/Z
     * must be inside {@code 0..15} and Y is clamped by {@link #setBlock}.
     */
    default void fill(int x1, int y1, int z1,
                      int x2, int y2, int z2,
                      BlockState state) {
        final int minX = Math.min(x1, x2);
        final int maxX = Math.max(x1, x2);
        final int minY = Math.min(y1, y2);
        final int maxY = Math.max(y1, y2);
        final int minZ = Math.min(z1, z2);
        final int maxZ = Math.max(z1, z2);
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int y = minY; y <= maxY; y++) {
                    setBlock(x, y, z, state);
                }
            }
        }
    }

    /** Fills one column between two inclusive world Y values. */
    default void fillColumn(int localX, int localZ, int fromY, int toY, BlockState state) {
        final int min = Math.min(fromY, toY);
        final int max = Math.max(fromY, toY);
        for (int y = min; y <= max; y++) {
            setBlock(localX, y, localZ, state);
        }
    }

    /**
     * Sets the biome for the 4x4x4 biome cell containing the given block.
     * The position uses the same local-X/Z and absolute-Y convention as
     * {@link #setBlock}.
     */
    void setBiome(int localX, int y, int localZ, Holder<Biome> biome);

    /**
     * Queues block-entity NBT at the given position. The tag must contain an
     * {@code id} field; {@code x}, {@code y} and {@code z} are written by the
     * context. Implementations that cannot support block entities may throw
     * {@link UnsupportedOperationException}.
     */
    default void setBlockEntity(int localX, int y, int localZ, CompoundTag tag) {
        throw new UnsupportedOperationException(
                "block entities are not supported by this generation context");
    }
}
