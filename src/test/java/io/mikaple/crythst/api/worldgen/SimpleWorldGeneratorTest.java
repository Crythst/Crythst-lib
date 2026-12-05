package io.mikaple.crythst.api.worldgen;

import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SimpleWorldGeneratorTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void flatGenerationWritesBaseFillerAndSurface() {
        final SimpleWorldGenerator generator = flat(63);
        final long seed = 1234L;
        final RecordingWorldGenContext context = context(generator, seed, new ChunkPos(0, 0), -64, 319, 63);

        generator.generate(context);

        final BlockState stone = Blocks.STONE.defaultBlockState();
        final BlockState dirt = Blocks.DIRT.defaultBlockState();
        final BlockState grass = Blocks.GRASS_BLOCK.defaultBlockState();

        assertSame(stone, context.block(0, -64, 0));
        assertSame(stone, context.block(15, 60, 15));
        assertSame(dirt, context.block(0, 61, 0));
        assertSame(dirt, context.block(0, 62, 0));
        assertSame(dirt, context.block(0, 63, 0));
        assertSame(grass, context.block(0, 64, 0));
        assertSame(Blocks.AIR.defaultBlockState(), context.block(0, 65, 0));
    }

    @Test
    void surfaceBelowSeaLevelIsCoveredWithWater() {
        final SimpleWorldGenerator generator = flat(70);
        final RecordingWorldGenContext context =
                context(generator, 7L, new ChunkPos(-1, 2), -64, 319, 70);

        generator.generate(context);

        assertSame(Blocks.GRASS_BLOCK.defaultBlockState(), context.block(4, 64, 4));
        assertSame(Blocks.WATER.defaultBlockState(), context.block(4, 65, 4));
        assertSame(Blocks.WATER.defaultBlockState(), context.block(4, 70, 4));
        assertSame(Blocks.AIR.defaultBlockState(), context.block(4, 71, 4));
    }

    @Test
    void heightVariationIsDeterministicForSeedAndChunkPosition() {
        final SimpleWorldGenerator generator = SimpleWorldGenerator.builder()
                .baseHeight(64)
                .heightVariation(12)
                .heightScale(16)
                .minY(-64)
                .maxY(319)
                .seaLevel(63)
                .build();

        final List<Integer> first = heights(generator, 99L, 0, 0);
        final List<Integer> repeated = heights(generator, 99L, 0, 0);
        final List<Integer> otherSeed = heights(generator, 100L, 0, 0);
        final List<Integer> otherChunk = heights(generator, 99L, 1, 0);

        assertEquals(first, repeated);
        assertNotEquals(first, otherSeed);
        assertNotEquals(first, otherChunk);
        assertTrue(first.stream().allMatch(height -> height >= -64 && height <= 319));
        assertTrue(first.stream().distinct().count() > 1, "variation should not be flat");
    }

    @Test
    void adjacentChunksShareTheSameAbsoluteHeightAtTheirBoundary() {
        final SimpleWorldGenerator generator = SimpleWorldGenerator.builder()
                .baseHeight(64)
                .heightVariation(10)
                .heightScale(24)
                .minY(-64)
                .maxY(319)
                .build();

        final int leftEdge = generator.heightAt(5L, 15, 7);
        final int rightEdge = generator.heightAt(5L, 16, 7);

        assertEquals(generator.surfaceHeightAt(5L, 15, 7), leftEdge);
        assertTrue(Math.abs(leftEdge - rightEdge) <= 10,
                "smooth noise should not jump by more than the configured variation");
    }

    @Test
    void customHeightFunctionReplacesTheBuiltInHeight() {
        final SimpleWorldGenerator generator = SimpleWorldGenerator.builder()
                .heightFunction((seed, x, z) -> 100)
                .minY(-64)
                .maxY(319)
                .build();

        assertEquals(100, generator.heightAt(1L, 0, 0));
        assertEquals(100, generator.heightAt(1L, -500, 900));
        assertEquals(100, generator.surfaceHeightAt(1L, 12, -34));
    }

    @Test
    void decoratorAndBiomeSelectorRunAfterTerrain() {
        // The context is an in-memory recorder, so any holder identity is enough.
        final Holder<Biome> plains = Holder.direct(null);
        final AtomicBoolean decorated = new AtomicBoolean();
        final SimpleWorldGenerator generator = SimpleWorldGenerator.builder()
                .base(Blocks.STONE.defaultBlockState())
                .surface(Blocks.GRASS_BLOCK.defaultBlockState())
                .baseHeight(64)
                .minY(-64)
                .maxY(319)
                .biomeSelector((context, x, z, surfaceY) -> plains)
                .decorator(context -> {
                    decorated.set(true);
                    context.setBlock(0, 200, 0, Blocks.GOLD_BLOCK.defaultBlockState());
                })
                .build();

        final RecordingWorldGenContext context =
                context(generator, 3L, new ChunkPos(2, 3), -64, 319, 63);
        generator.generate(context);

        assertTrue(decorated.get());
        assertSame(Blocks.GOLD_BLOCK.defaultBlockState(), context.block(0, 200, 0));
        assertEquals(plains, context.biome(0, 64, 0));
        assertEquals(plains, context.biome(15, 64, 15));
    }

    @Test
    void fromSettingsUsesTheCanonicalKeys() {
        final WorldGenSettings settings = WorldGenSettings.EMPTY
                .withInt(SimpleWorldGenerator.KEY_MIN_Y, 0)
                .withInt(SimpleWorldGenerator.KEY_HEIGHT, 128)
                .withInt(SimpleWorldGenerator.KEY_SEA_LEVEL, 40)
                .withInt(SimpleWorldGenerator.KEY_BASE_HEIGHT, 48)
                .withInt(SimpleWorldGenerator.KEY_HEIGHT_VARIATION, 4)
                .withInt(SimpleWorldGenerator.KEY_FILLER_DEPTH, 2)
                .withString(SimpleWorldGenerator.KEY_BASE_BLOCK, "minecraft:andesite")
                .withString(SimpleWorldGenerator.KEY_FILLER_BLOCK, "minecraft:gravel")
                .withString(SimpleWorldGenerator.KEY_SURFACE_BLOCK, "minecraft:snow_block");

        final SimpleWorldGenerator generator = SimpleWorldGenerator.fromSettings(settings);

        assertEquals(0, generator.minY());
        assertEquals(127, generator.maxY());
        assertEquals(40, generator.seaLevel());
        assertEquals(48, generator.baseHeight());
        assertEquals(2, generator.fillerDepth());
        assertSame(Blocks.ANDESITE.defaultBlockState(), generator.baseBlock());
        assertSame(Blocks.GRAVEL.defaultBlockState(), generator.fillerBlock());
        assertSame(Blocks.SNOW_BLOCK.defaultBlockState(), generator.surfaceBlock());
    }

    @Test
    void builderValidationRejectsInvalidConfigurations() {
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().minY(0).maxY(0).build());
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().heightVariation(-1));
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().heightScale(0));
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().fillerDepth(-1));
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().baseHeight(400).build());
        assertThrows(IllegalArgumentException.class,
                () -> SimpleWorldGenerator.builder().seaLevel(-65).build());
        assertThrows(NullPointerException.class,
                () -> SimpleWorldGenerator.builder().base(null));
    }

    private static SimpleWorldGenerator flat(int seaLevel) {
        return SimpleWorldGenerator.builder()
                .base(Blocks.STONE.defaultBlockState())
                .filler(Blocks.DIRT.defaultBlockState())
                .surface(Blocks.GRASS_BLOCK.defaultBlockState())
                .fillerDepth(3)
                .baseHeight(64)
                .heightVariation(0)
                .minY(-64)
                .maxY(319)
                .seaLevel(seaLevel)
                .build();
    }

    private static RecordingWorldGenContext context(SimpleWorldGenerator generator,
                                                   long seed,
                                                   ChunkPos pos,
                                                   int minY,
                                                   int maxY,
                                                   int seaLevel) {
        return new RecordingWorldGenContext(seed, pos, minY, maxY, seaLevel,
                (localX, localZ) -> generator.surfaceHeightAt(seed,
                        pos.getMinBlockX() + localX,
                        pos.getMinBlockZ() + localZ));
    }

    private static List<Integer> heights(SimpleWorldGenerator generator,
                                         long seed,
                                         int chunkX,
                                         int chunkZ) {
        final int baseX = chunkX * 16;
        final int baseZ = chunkZ * 16;
        final List<Integer> result = new ArrayList<>(256);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                result.add(generator.heightAt(seed, baseX + x, baseZ + z));
            }
        }
        return result;
    }
}
