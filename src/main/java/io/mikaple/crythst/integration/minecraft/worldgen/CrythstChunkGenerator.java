package io.mikaple.crythst.integration.minecraft.worldgen;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.mikaple.crythst.api.worldgen.SimpleWorldGenerator;
import io.mikaple.crythst.api.worldgen.WorldGenRegistry;
import io.mikaple.crythst.api.worldgen.WorldGenSettings;
import io.mikaple.crythst.api.worldgen.WorldGenTerrainSampler;
import io.mikaple.crythst.api.worldgen.WorldGenerator;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.NoiseColumn;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.RandomSupport;
import net.minecraft.world.level.levelgen.WorldgenRandom;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.densityfunction.SamplerContext;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * A vanilla {@link ChunkGenerator} that delegates terrain to a
 * {@link WorldGenerator} registered in {@link WorldGenRegistry}.
 *
 * <p>The datapack type is {@code crythst:simple}. Its JSON shape is:</p>
 *
 * <pre>{@code
 * {
 *   "type": "crythst:simple",
 *   "biome_source": { "type": "minecraft:fixed", "biome": "minecraft:plains" },
 *   "generator": "crythst:simple",
 *   "settings": {
 *     "min_y": -64,
 *     "height": 384,
 *     "sea_level": 63,
 *     "base_height": 64,
 *     "height_variation": 12,
 *     "height_scale": 48,
 *     "base_block": "minecraft:stone",
 *     "filler_block": "minecraft:dirt",
 *     "surface_block": "minecraft:grass_block",
 *     "fluid_block": "minecraft:water"
 *   }
 * }
 * }</pre>
 *
 * <p>Terrain is generated synchronously inside {@link #buildTerrain} and
 * returned as an already-completed future. Vanilla invokes that method on its
 * chunk-generation executor, so no extra executor or client-side class is
 * involved.</p>
 */
public final class CrythstChunkGenerator extends ChunkGenerator {
    /** Registry id of this chunk generator codec. */
    public static final Identifier ID = Identifier.parse("crythst:simple");

    public static final MapCodec<CrythstChunkGenerator> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(
                    BiomeSource.CODEC.fieldOf("biome_source")
                            .forGetter(generator -> generator.biomeSource),
                    Identifier.CODEC.fieldOf("generator")
                            .forGetter(generator -> generator.generatorId),
                    CompoundTag.CODEC.fieldOf("settings")
                            .forGetter(generator -> generator.settings.toTag())
            ).apply(instance, instance.stable(CrythstChunkGenerator::fromTag)));

    private final Identifier generatorId;
    private final WorldGenSettings settings;
    private final int minY;
    private final int height;
    private final int seaLevel;
    private final SimpleWorldGenerator fallbackSampler;

    private volatile WorldGenerator generator;
    private volatile long generatorSeed = Long.MIN_VALUE;

    /**
     * Creates a generator instance. The factory for {@code generatorId} must
     * be registered in {@link WorldGenRegistry}.
     */
    public CrythstChunkGenerator(BiomeSource biomeSource,
                                 Identifier generatorId,
                                 WorldGenSettings settings) {
        super(Objects.requireNonNull(biomeSource, "biomeSource"));
        this.generatorId = Objects.requireNonNull(generatorId, "generatorId");
        this.settings = Objects.requireNonNull(settings, "settings");
        this.minY = settings.getInt(SimpleWorldGenerator.KEY_MIN_Y,
                SimpleWorldGenerator.DEFAULT_MIN_Y);

        final Optional<Integer> configuredHeight = settings.findInt(SimpleWorldGenerator.KEY_HEIGHT);
        final int resolvedHeight;
        if (configuredHeight.isPresent()) {
            resolvedHeight = configuredHeight.get();
        } else {
            final int maxY = settings.getInt(SimpleWorldGenerator.KEY_MAX_Y,
                    SimpleWorldGenerator.DEFAULT_MAX_Y);
            final long range = (long) maxY - minY + 1L;
            if (range <= 0L || range > Integer.MAX_VALUE) {
                throw new IllegalArgumentException(
                        "Invalid world height range: minY=" + minY + ", maxY=" + maxY);
            }
            resolvedHeight = (int) range;
        }
        if (resolvedHeight <= 0) {
            throw new IllegalArgumentException("World height must be positive: " + resolvedHeight);
        }
        this.height = resolvedHeight;
        final long resolvedMaxY = (long) minY + height - 1L;
        if (resolvedMaxY > Integer.MAX_VALUE) {
            throw new IllegalArgumentException(
                    "World height range overflows: minY=" + minY + ", height=" + height);
        }
        final int maxY = (int) resolvedMaxY;
        this.seaLevel = settings.findInt(SimpleWorldGenerator.KEY_SEA_LEVEL)
                .orElse(Mth.clamp(SimpleWorldGenerator.DEFAULT_SEA_LEVEL, minY, maxY));
        this.fallbackSampler = SimpleWorldGenerator.fromSettings(settings);

        if (!WorldGenRegistry.contains(generatorId)) {
            throw new IllegalArgumentException(
                    "No world generator registered for '" + generatorId
                            + "'. Registered ids: " + WorldGenRegistry.ids());
        }
    }

    private static CrythstChunkGenerator fromTag(BiomeSource biomeSource,
                                                 Identifier generatorId,
                                                 CompoundTag settings) {
        return new CrythstChunkGenerator(biomeSource, generatorId,
                WorldGenSettings.fromTag(settings));
    }

    @Override
    protected MapCodec<? extends ChunkGenerator> codec() {
        return CODEC;
    }

    @Override
    public CompletableFuture<ChunkAccess> buildTerrain(ChunkAccess chunk,
                                                       Blender blender,
                                                       RandomState randomState,
                                                       StructureManager structureManager,
                                                       BiomeManager biomeManager,
                                                       @Nullable WorldGenRegion carverBiomeRegion,
                                                       Set<Holder<Biome>> possibleBiomes) {
        if (SharedConstants.debugVoidTerrain(chunk.getPos())) {
            return CompletableFuture.completedFuture(chunk);
        }

        final long seed = seed(randomState);
        final WorldGenerator generator = generator(seed);
        final WorldGenTerrainSampler sampler = sampler(seed);
        final ChunkPos pos = chunk.getPos();
        final WorldgenRandom random = new WorldgenRandom(new LegacyRandomSource(seed));
        random.setDecorationSeed(seed, pos.x(), pos.z());

        final MinecraftWorldGenContext context = new MinecraftWorldGenContext(
                chunk,
                seed,
                seaLevel,
                random,
                (localX, localZ) -> sampler.surfaceHeightAt(
                        seed,
                        pos.getMinBlockX() + localX,
                        pos.getMinBlockZ() + localZ));

        generator.generate(context);
        return CompletableFuture.completedFuture(chunk);
    }

    @Override
    public int getBaseHeight(int x,
                             int z,
                             Heightmap.Types type,
                             LevelHeightAccessor heightAccessor,
                             RandomState randomState) {
        final long seed = seed(randomState);
        final int surfaceY = sampler(seed).surfaceHeightAt(seed, x, z);
        final boolean fluidCounts = type.isOpaque().test(Blocks.WATER.defaultBlockState());
        final int topY = fluidCounts ? Math.max(surfaceY, seaLevel) : surfaceY;
        return Mth.clamp(topY + 1, heightAccessor.getMinY(), heightAccessor.getMaxY() + 1);
    }

    @Override
    public NoiseColumn getBaseColumn(int x,
                                     int z,
                                     LevelHeightAccessor heightAccessor,
                                     RandomState randomState) {
        final long seed = seed(randomState);
        final WorldGenTerrainSampler sampler = sampler(seed);
        final int columnMinY = heightAccessor.getMinY();
        final int columnHeight = heightAccessor.getHeight();
        final BlockState[] states = new BlockState[columnHeight];
        final BlockState air = Blocks.AIR.defaultBlockState();
        for (int index = 0; index < columnHeight; index++) {
            final BlockState state = sampler.blockAt(seed, x, z, columnMinY + index);
            states[index] = state == null ? air : state;
        }
        return new NoiseColumn(columnMinY, states);
    }

    @Override
    public int getGenDepth() {
        return height;
    }

    @Override
    public int getMinY() {
        return minY;
    }

    @Override
    public int getSeaLevel() {
        return seaLevel;
    }

    @Override
    public int getSpawnHeight(LevelHeightAccessor heightAccessor) {
        return Mth.clamp(fallbackSampler.baseHeight() + 1,
                heightAccessor.getMinY(), heightAccessor.getMaxY() + 1);
    }

    @Override
    public void spawnOriginalMobs(WorldGenRegion worldGenRegion) {
        if (!settings.getBoolean(SimpleWorldGenerator.KEY_SPAWN_MOBS, true)) {
            return;
        }
        final ChunkPos center = worldGenRegion.getCenter();
        final BlockPos sourcePos = center.getWorldPosition().atY(worldGenRegion.getMaxY());
        final WorldgenRandom random = new WorldgenRandom(
                new LegacyRandomSource(RandomSupport.generateUniqueSeed()));
        random.setDecorationSeed(worldGenRegion.getSeed(),
                center.getMinBlockX(), center.getMinBlockZ());
        NaturalSpawner.spawnMobsForChunkGeneration(worldGenRegion, sourcePos, center, random);
    }

    @Override
    public void addDebugScreenInfo(List<String> result,
                                   RandomState randomState,
                                   BlockPos feetPos,
                                   SamplerContext samplerContext) {
        final long seed = seed(randomState);
        result.add("Crythst generator: " + generatorId);
        result.add("Crythst height: " + sampler(seed)
                .surfaceHeightAt(seed, feetPos.getX(), feetPos.getZ())
                + " (minY=" + minY + ", height=" + height + ", sea=" + seaLevel + ')');
    }

    /** Registry id of the factory used by this dimension. */
    public Identifier generatorId() {
        return generatorId;
    }

    /** Immutable settings decoded from the dimension JSON. */
    public WorldGenSettings settings() {
        return settings;
    }

    private WorldGenerator generator(long seed) {
        final WorldGenerator current = generator;
        if (current != null && generatorSeed == seed) {
            return current;
        }
        synchronized (this) {
            if (generator == null || generatorSeed != seed) {
                generator = WorldGenRegistry.create(generatorId, settings, biomeSource, seed);
                generatorSeed = seed;
            }
            return generator;
        }
    }

    private WorldGenTerrainSampler sampler(long seed) {
        final WorldGenerator current = generator(seed);
        return current instanceof WorldGenTerrainSampler sampler ? sampler : fallbackSampler;
    }

    @SuppressWarnings("deprecation")
    private static long seed(RandomState randomState) {
        return randomState.seed();
    }

    @Override
    public String toString() {
        return "CrythstChunkGenerator{id=" + generatorId
                + ", minY=" + minY
                + ", height=" + height
                + ", seaLevel=" + seaLevel
                + '}';
    }
}
