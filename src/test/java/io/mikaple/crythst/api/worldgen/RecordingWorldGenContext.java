package io.mikaple.crythst.api.worldgen;

import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.IntBinaryOperator;

/** Pure in-memory context used by the worldgen API tests. */
final class RecordingWorldGenContext implements WorldGenContext {
    private final long seed;
    private final ChunkPos pos;
    private final int minY;
    private final int maxY;
    private final int seaLevel;
    private final IntBinaryOperator height;
    private final RandomSource random;
    private final Map<Long, BlockState> blocks = new LinkedHashMap<>();
    private final Map<Long, Holder<Biome>> biomes = new LinkedHashMap<>();
    private final Map<Long, CompoundTag> blockEntities = new LinkedHashMap<>();

    RecordingWorldGenContext(long seed,
                             ChunkPos pos,
                             int minY,
                             int maxY,
                             int seaLevel,
                             IntBinaryOperator height) {
        this.seed = seed;
        this.pos = pos;
        this.minY = minY;
        this.maxY = maxY;
        this.seaLevel = seaLevel;
        this.height = height;
        this.random = RandomSource.create(seed);
    }

    @Override
    public long seed() {
        return seed;
    }

    @Override
    public ChunkPos chunkPos() {
        return pos;
    }

    @Override
    public int minY() {
        return minY;
    }

    @Override
    public int maxY() {
        return maxY;
    }

    @Override
    public int seaLevel() {
        return seaLevel;
    }

    @Override
    public RandomSource random() {
        return random;
    }

    @Override
    public int heightAt(int localX, int localZ) {
        return height.applyAsInt(localX, localZ);
    }

    @Override
    public void setBlock(int localX, int y, int localZ, BlockState state) {
        checkColumn(localX, localZ);
        if (y < minY || y > maxY) {
            return;
        }
        blocks.put(key(localX, y, localZ), state);
    }

    @Override
    public void setBiome(int localX, int y, int localZ, Holder<Biome> biome) {
        checkColumn(localX, localZ);
        biomes.put(key(localX, y, localZ), biome);
    }

    @Override
    public void setBlockEntity(int localX, int y, int localZ, CompoundTag tag) {
        checkColumn(localX, localZ);
        blockEntities.put(key(localX, y, localZ), tag.copy());
    }

    BlockState block(int localX, int y, int localZ) {
        return blocks.getOrDefault(key(localX, y, localZ), Blocks.AIR.defaultBlockState());
    }

    Holder<Biome> biome(int localX, int y, int localZ) {
        return biomes.get(key(localX, y, localZ));
    }

    CompoundTag blockEntity(int localX, int y, int localZ) {
        return blockEntities.get(key(localX, y, localZ));
    }

    int writtenBlocks() {
        return blocks.size();
    }

    private static long key(int x, int y, int z) {
        return ((long) y & 0xFFFFFFFFL) << 32
                | ((long) (x & 15) << 4)
                | (z & 15);
    }

    private static void checkColumn(int localX, int localZ) {
        if (localX < 0 || localX > 15 || localZ < 0 || localZ > 15) {
            throw new IllegalArgumentException("local X/Z outside 0..15: " + localX + ", " + localZ);
        }
    }
}
