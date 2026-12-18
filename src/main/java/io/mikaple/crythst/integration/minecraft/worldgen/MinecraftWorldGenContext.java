package io.mikaple.crythst.integration.minecraft.worldgen;

import io.mikaple.crythst.api.worldgen.WorldGenContext;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.QuartPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Objects;
import java.util.function.IntBinaryOperator;

/**
 * {@link WorldGenContext} backed by the vanilla chunk currently being
 * generated. All writes go directly to the proto-chunk; no world edit backend
 * or client-side update path is involved.
 */
final class MinecraftWorldGenContext implements WorldGenContext {
    private final ChunkAccess chunk;
    private final long seed;
    private final int seaLevel;
    private final RandomSource random;
    private final IntBinaryOperator height;
    private final int minBlockX;
    private final int minBlockZ;
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();

    MinecraftWorldGenContext(ChunkAccess chunk,
                             long seed,
                             int seaLevel,
                             RandomSource random,
                             IntBinaryOperator height) {
        this.chunk = Objects.requireNonNull(chunk, "chunk");
        this.seed = seed;
        this.seaLevel = seaLevel;
        this.random = Objects.requireNonNull(random, "random");
        this.height = Objects.requireNonNull(height, "height");
        final ChunkPos pos = chunk.getPos();
        this.minBlockX = pos.getMinBlockX();
        this.minBlockZ = pos.getMinBlockZ();
    }

    @Override
    public long seed() {
        return seed;
    }

    @Override
    public ChunkPos chunkPos() {
        return chunk.getPos();
    }

    @Override
    public int minY() {
        return chunk.getMinY();
    }

    @Override
    public int maxY() {
        return chunk.getMaxY();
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
        checkColumn(localX, localZ);
        return height.applyAsInt(localX, localZ);
    }

    @Override
    public void setBlock(int localX, int y, int localZ, BlockState state) {
        checkColumn(localX, localZ);
        Objects.requireNonNull(state, "state");
        if (chunk.isOutsideBuildHeight(y)) {
            return;
        }
        cursor.set(minBlockX + localX, y, minBlockZ + localZ);
        chunk.setBlockState(cursor, state);
    }

    @Override
    public void setBiome(int localX, int y, int localZ, Holder<Biome> biome) {
        checkColumn(localX, localZ);
        Objects.requireNonNull(biome, "biome");
        if (chunk.isOutsideBuildHeight(y)) {
            return;
        }

        final int sectionIndex = chunk.getSectionIndex(y);
        final LevelChunkSection section = chunk.getSection(sectionIndex);
        final int blockX = minBlockX + localX;
        final int blockZ = minBlockZ + localZ;
        final int sectionMinY = SectionPos.sectionToBlockCoord(
                chunk.getSectionYFromSectionIndex(sectionIndex));

        final int quartMinX = QuartPos.fromBlock(minBlockX);
        final int quartMinY = QuartPos.fromBlock(sectionMinY);
        final int quartMinZ = QuartPos.fromBlock(minBlockZ);
        section.fillBiomesFromNoise(
                (quartX, quartY, quartZ) -> {
                    final int cellBlockX = QuartPos.toBlock(quartX);
                    final int cellBlockY = QuartPos.toBlock(quartY);
                    final int cellBlockZ = QuartPos.toBlock(quartZ);
                    final boolean target = blockX >= cellBlockX && blockX < cellBlockX + 4
                            && y >= cellBlockY && y < cellBlockY + 4
                            && blockZ >= cellBlockZ && blockZ < cellBlockZ + 4;
                    return target ? biome : chunk.getNoiseBiome(quartX, quartY, quartZ);
                },
                quartMinX, quartMinY, quartMinZ);
    }

    @Override
    public void setBlockEntity(int localX, int y, int localZ, CompoundTag tag) {
        checkColumn(localX, localZ);
        Objects.requireNonNull(tag, "tag");
        if (chunk.isOutsideBuildHeight(y)) {
            return;
        }
        if (!tag.contains("id")) {
            throw new IllegalArgumentException(
                    "block entity NBT must contain an 'id' field at local ("
                            + localX + ", " + y + ", " + localZ + ')');
        }
        final CompoundTag positioned = tag.copy();
        positioned.putInt("x", minBlockX + localX);
        positioned.putInt("y", y);
        positioned.putInt("z", minBlockZ + localZ);
        chunk.setBlockEntityNbt(positioned);
    }

    private static void checkColumn(int localX, int localZ) {
        if (localX < 0 || localX > 15 || localZ < 0 || localZ > 15) {
            throw new IllegalArgumentException(
                    "chunk-local X/Z must be inside 0..15: (" + localX + ", " + localZ + ')');
        }
    }
}
