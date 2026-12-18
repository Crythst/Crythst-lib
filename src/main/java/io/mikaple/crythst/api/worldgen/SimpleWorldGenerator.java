package io.mikaple.crythst.api.worldgen;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;
import java.util.Optional;

/**
 * Builder-based generator for flat, heightmap and simple value-noise terrain.
 *
 * <p>The common case is intentionally short:</p>
 *
 * <pre>{@code
 * WorldGenerator generator = SimpleWorldGenerator.builder()
 *         .base(Blocks.STONE.defaultBlockState())
 *         .surface(Blocks.GRASS_BLOCK.defaultBlockState())
 *         .baseHeight(64)
 *         .build();
 * }</pre>
 *
 * <p>Each column is filled with a base block, an optional filler layer and a
 * surface block. When the surface is below {@link Builder#seaLevel(int)} the
 * remaining space is filled with water. Height variation is a deterministic,
 * smoothly interpolated value noise based on absolute world coordinates, so
 * neighbouring chunks join without seams. A custom {@link HeightFunction}
 * replaces the built-in height calculation.</p>
 *
 * <p>This class is also a {@link WorldGenTerrainSampler}: its height and
 * column queries are exact and do not allocate a chunk.</p>
 */
public final class SimpleWorldGenerator implements WorldGenerator, WorldGenTerrainSampler {
    /** Default registry id used by {@link #FACTORY}. */
    public static final Identifier DEFAULT_ID = Identifier.parse("crythst:simple");

    public static final int DEFAULT_MIN_Y = -64;
    public static final int DEFAULT_MAX_Y = 319;
    public static final int DEFAULT_SEA_LEVEL = 63;
    public static final int DEFAULT_BASE_HEIGHT = 64;
    public static final int DEFAULT_FILLER_DEPTH = 3;
    public static final int DEFAULT_HEIGHT_SCALE = 32;

    public static final String KEY_MIN_Y = "min_y";
    public static final String KEY_MAX_Y = "max_y";
    public static final String KEY_HEIGHT = "height";
    public static final String KEY_SEA_LEVEL = "sea_level";
    public static final String KEY_BASE_HEIGHT = "base_height";
    public static final String KEY_HEIGHT_VARIATION = "height_variation";
    public static final String KEY_HEIGHT_SCALE = "height_scale";
    public static final String KEY_BASE_BLOCK = "base_block";
    public static final String KEY_FILLER_BLOCK = "filler_block";
    public static final String KEY_SURFACE_BLOCK = "surface_block";
    public static final String KEY_FLUID_BLOCK = "fluid_block";
    public static final String KEY_FILLER_DEPTH = "filler_depth";
    public static final String KEY_SPAWN_MOBS = "spawn_mobs";

    /** Factory reading the canonical settings keys documented on this class. */
    public static final WorldGenFactory FACTORY =
            (id, settings, biomeSource, seed) -> fromSettings(settings);

    private final int baseHeight;
    private final int heightVariation;
    private final int heightScale;
    private final int fillerDepth;
    private final int seaLevel;
    private final int minY;
    private final int maxY;
    private final BlockState baseBlock;
    private final BlockState fillerBlock;
    private final BlockState surfaceBlock;
    private final BlockState fluidBlock;
    private final HeightFunction heightFunction;
    private final BiomeSelector biomeSelector;
    private final WorldGenerator decorator;

    private SimpleWorldGenerator(Builder builder) {
        this.baseHeight = builder.baseHeight;
        this.heightVariation = builder.heightVariation;
        this.heightScale = builder.heightScale;
        this.fillerDepth = builder.fillerDepth;
        this.seaLevel = builder.seaLevel;
        this.minY = builder.minY;
        this.maxY = builder.maxY;
        this.baseBlock = builder.baseBlock;
        this.fillerBlock = builder.fillerBlock;
        this.surfaceBlock = builder.surfaceBlock;
        this.fluidBlock = builder.fluidBlock;
        this.heightFunction = builder.heightFunction;
        this.biomeSelector = builder.biomeSelector;
        this.decorator = builder.decorator;
    }

    /** Creates a builder with stone base, dirt filler and grass surface. */
    public static Builder builder() {
        return new Builder();
    }

    /** Creates a builder whose base block is supplied up front. */
    public static Builder builder(BlockState baseBlock) {
        return new Builder().base(baseBlock);
    }

    /** Creates a builder whose average surface height is supplied up front. */
    public static Builder builder(int baseHeight) {
        return new Builder().baseHeight(baseHeight);
    }

    /**
     * Builds a generator from the canonical settings keys. Missing keys use
     * the same defaults as the builder.
     */
    public static SimpleWorldGenerator fromSettings(WorldGenSettings settings) {
        Objects.requireNonNull(settings, "settings");
        final int minY = settings.getInt(KEY_MIN_Y, DEFAULT_MIN_Y);
        final Optional<Integer> configuredHeight = settings.findInt(KEY_HEIGHT);
        final int maxY;
        if (configuredHeight.isPresent()) {
            final int worldHeight = configuredHeight.get();
            if (worldHeight <= 0) {
                throw new IllegalArgumentException("World height must be positive: " + worldHeight);
            }
            final long computedMax = (long) minY + worldHeight - 1L;
            if (computedMax > Integer.MAX_VALUE) {
                throw new IllegalArgumentException("World height is too large: " + worldHeight);
            }
            maxY = (int) computedMax;
        } else {
            maxY = settings.getInt(KEY_MAX_Y, DEFAULT_MAX_Y);
        }

        final int defaultBaseHeight = Math.clamp((long) DEFAULT_BASE_HEIGHT, minY, maxY);
        final int defaultSeaLevel = Math.clamp((long) DEFAULT_SEA_LEVEL, minY, maxY);
        return builder()
                .minY(minY)
                .maxY(maxY)
                .seaLevel(settings.findInt(KEY_SEA_LEVEL).orElse(defaultSeaLevel))
                .baseHeight(settings.findInt(KEY_BASE_HEIGHT).orElse(defaultBaseHeight))
                .heightVariation(settings.getInt(KEY_HEIGHT_VARIATION, 0))
                .heightScale(settings.getInt(KEY_HEIGHT_SCALE, DEFAULT_HEIGHT_SCALE))
                .fillerDepth(settings.getInt(KEY_FILLER_DEPTH, DEFAULT_FILLER_DEPTH))
                .base(block(settings.getString(KEY_BASE_BLOCK, "minecraft:stone"), KEY_BASE_BLOCK))
                .filler(block(settings.getString(KEY_FILLER_BLOCK, "minecraft:dirt"), KEY_FILLER_BLOCK))
                .surface(block(settings.getString(KEY_SURFACE_BLOCK, "minecraft:grass_block"),
                        KEY_SURFACE_BLOCK))
                .fluid(block(settings.getString(KEY_FLUID_BLOCK, "minecraft:water"), KEY_FLUID_BLOCK))
                .build();
    }

    private static BlockState block(String id, String key) {
        final Identifier location = Identifier.tryParse(id);
        if (location == null) {
            throw new IllegalArgumentException("Invalid block id in '" + key + "': " + id);
        }
        return BuiltInRegistries.BLOCK.getOptional(location)
                .map(Block::defaultBlockState)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Unknown block id in '" + key + "': " + id));
    }

    @Override
    public void generate(WorldGenContext context) {
        Objects.requireNonNull(context, "context");
        final ChunkPos pos = context.chunkPos();
        final long seed = context.seed();
        final int writeMinY = Math.max(minY, context.minY());
        final int writeMaxY = Math.min(maxY, context.maxY());
        if (writeMinY > writeMaxY) {
            return;
        }

        for (int localZ = 0; localZ < 16; localZ++) {
            for (int localX = 0; localX < 16; localX++) {
                final int blockX = pos.getMinBlockX() + localX;
                final int blockZ = pos.getMinBlockZ() + localZ;
                final int surfaceY = Math.clamp((long) heightAt(seed, blockX, blockZ), writeMinY, writeMaxY);

                final int fillerBottom = Math.max(writeMinY, surfaceY - fillerDepth);
                final int fillerTop = surfaceY - 1;
                final int baseTop = fillerBottom - 1;

                if (baseTop >= writeMinY) {
                    context.fillColumn(localX, localZ, writeMinY, baseTop, baseBlock);
                }
                if (fillerDepth > 0 && fillerTop >= fillerBottom) {
                    context.fillColumn(localX, localZ, fillerBottom, fillerTop, fillerBlock);
                }
                context.setBlock(localX, surfaceY, localZ, surfaceBlock);

                if (surfaceY < seaLevel && surfaceY < writeMaxY) {
                    final int waterTop = Math.min(seaLevel, writeMaxY);
                    context.fillColumn(localX, localZ, surfaceY + 1, waterTop, fluidBlock);
                }

                if (biomeSelector != null) {
                    final Holder<Biome> biome = biomeSelector.select(context, localX, localZ, surfaceY);
                    if (biome != null) {
                        context.setBiome(localX, surfaceY, localZ, biome);
                    }
                }
            }
        }

        if (decorator != null) {
            decorator.generate(context);
        }
    }

    @Override
    public int surfaceHeightAt(long seed, int blockX, int blockZ) {
        return heightAt(seed, blockX, blockZ);
    }

    /**
     * Height of the topmost solid block at an absolute column. The result is
     * always inside {@code [minY, maxY]}.
     */
    public int heightAt(long seed, int blockX, int blockZ) {
        int height;
        if (heightFunction != null) {
            height = heightFunction.heightAt(seed, blockX, blockZ);
        } else {
            height = baseHeight;
            if (heightVariation > 0) {
                final double noise = valueNoise(seed, blockX, blockZ, heightScale);
                height += (int) Math.round(noise * heightVariation);
            }
        }
        return Math.clamp((long) height, minY, maxY);
    }

    @Override
    public BlockState blockAt(long seed, int blockX, int blockZ, int blockY) {
        if (blockY < minY) {
            return Blocks.AIR.defaultBlockState();
        }
        final int surfaceY = heightAt(seed, blockX, blockZ);
        if (blockY > surfaceY) {
            return blockY <= seaLevel ? fluidBlock : Blocks.AIR.defaultBlockState();
        }
        if (blockY == surfaceY) {
            return surfaceBlock;
        }
        final int fillerBottom = Math.max(minY, surfaceY - fillerDepth);
        return blockY >= fillerBottom ? fillerBlock : baseBlock;
    }

    public int baseHeight() {
        return baseHeight;
    }

    public int heightVariation() {
        return heightVariation;
    }

    public int heightScale() {
        return heightScale;
    }

    public int fillerDepth() {
        return fillerDepth;
    }

    public int seaLevel() {
        return seaLevel;
    }

    public int minY() {
        return minY;
    }

    public int maxY() {
        return maxY;
    }

    public BlockState baseBlock() {
        return baseBlock;
    }

    public BlockState fillerBlock() {
        return fillerBlock;
    }

    public BlockState surfaceBlock() {
        return surfaceBlock;
    }

    public BlockState fluidBlock() {
        return fluidBlock;
    }

    @Override
    public String toString() {
        return "SimpleWorldGenerator{"
                + "baseHeight=" + baseHeight
                + ", heightVariation=" + heightVariation
                + ", heightScale=" + heightScale
                + ", fillerDepth=" + fillerDepth
                + ", seaLevel=" + seaLevel
                + ", minY=" + minY
                + ", maxY=" + maxY
                + '}';
    }

    private static double valueNoise(long seed, int blockX, int blockZ, int scale) {
        final double gridX = (double) blockX / scale;
        final double gridZ = (double) blockZ / scale;
        final int x0 = (int) Math.floor(gridX);
        final int z0 = (int) Math.floor(gridZ);
        final double tx = smooth(gridX - x0);
        final double tz = smooth(gridZ - z0);

        final double v00 = hash(seed, x0, z0);
        final double v10 = hash(seed, x0 + 1, z0);
        final double v01 = hash(seed, x0, z0 + 1);
        final double v11 = hash(seed, x0 + 1, z0 + 1);

        return lerp(lerp(v00, v10, tx), lerp(v01, v11, tx), tz);
    }

    private static double smooth(double value) {
        return value * value * (3.0 - 2.0 * value);
    }

    private static double lerp(double from, double to, double delta) {
        return from + (to - from) * delta;
    }

    private static double hash(long seed, int x, int z) {
        long mixed = mix64(seed ^ 0x9E3779B97F4A7C15L);
        mixed = mix64(mixed ^ x * 0xBF58476D1CE4E5B9L);
        mixed = mix64(mixed ^ z * 0x94D049BB133111EBL);
        return ((mixed >>> 11) * 0x1.0p-53) * 2.0 - 1.0;
    }

    private static long mix64(long value) {
        value = (value ^ value >>> 30) * 0xBF58476D1CE4E5B9L;
        value = (value ^ value >>> 27) * 0x94D049BB133111EBL;
        return value ^ value >>> 31;
    }

    /** Custom height callback. Coordinates are absolute world coordinates. */
    @FunctionalInterface
    public interface HeightFunction {
        int heightAt(long seed, int blockX, int blockZ);
    }

    /** Optional per-column biome selection after terrain has been written. */
    @FunctionalInterface
    public interface BiomeSelector {
        Holder<Biome> select(WorldGenContext context, int localX, int localZ, int surfaceY);
    }

    /** Builder for {@link SimpleWorldGenerator}. */
    public static final class Builder {
        private int baseHeight = DEFAULT_BASE_HEIGHT;
        private int heightVariation = 0;
        private int heightScale = DEFAULT_HEIGHT_SCALE;
        private int fillerDepth = DEFAULT_FILLER_DEPTH;
        private int seaLevel = DEFAULT_SEA_LEVEL;
        private int minY = DEFAULT_MIN_Y;
        private int maxY = DEFAULT_MAX_Y;
        private BlockState baseBlock = Blocks.STONE.defaultBlockState();
        private BlockState fillerBlock = Blocks.DIRT.defaultBlockState();
        private BlockState surfaceBlock = Blocks.GRASS_BLOCK.defaultBlockState();
        private BlockState fluidBlock = Blocks.WATER.defaultBlockState();
        private HeightFunction heightFunction;
        private BiomeSelector biomeSelector;
        private WorldGenerator decorator;

        private Builder() {
        }

        /** Average surface height before height variation. */
        public Builder baseHeight(int value) {
            this.baseHeight = value;
            return this;
        }

        /** Alias for {@link #baseHeight(int)}. */
        public Builder height(int value) {
            return baseHeight(value);
        }

        /** Maximum +/- change produced by the built-in value noise. */
        public Builder heightVariation(int value) {
            this.heightVariation = Validate.atLeast(value, 0, "heightVariation");
            return this;
        }

        /** Horizontal scale of the built-in value noise, in blocks. */
        public Builder heightScale(int value) {
            this.heightScale = Validate.atLeast(value, 1, "heightScale");
            return this;
        }

        /** Number of filler blocks directly below the surface. */
        public Builder fillerDepth(int value) {
            this.fillerDepth = Validate.atLeast(value, 0, "fillerDepth");
            return this;
        }

        public Builder minY(int value) {
            this.minY = value;
            return this;
        }

        public Builder maxY(int value) {
            this.maxY = value;
            return this;
        }

        /** Sets both vertical bounds. */
        public Builder worldHeight(int minY, int maxY) {
            return minY(minY).maxY(maxY);
        }

        public Builder seaLevel(int value) {
            this.seaLevel = value;
            return this;
        }

        public Builder base(BlockState value) {
            this.baseBlock = Validate.notNull(value, "baseBlock");
            return this;
        }

        /** Alias for {@link #baseHeight(int)}. */
        public Builder base(int value) {
            return baseHeight(value);
        }

        public Builder filler(BlockState value) {
            this.fillerBlock = Validate.notNull(value, "fillerBlock");
            return this;
        }

        public Builder surface(BlockState value) {
            this.surfaceBlock = Validate.notNull(value, "surfaceBlock");
            return this;
        }

        public Builder fluid(BlockState value) {
            this.fluidBlock = Validate.notNull(value, "fluidBlock");
            return this;
        }

        /** Replaces the built-in base-height + variation calculation. */
        public Builder heightFunction(HeightFunction value) {
            this.heightFunction = Validate.notNull(value, "heightFunction");
            return this;
        }

        public Builder biomeSelector(BiomeSelector value) {
            this.biomeSelector = Validate.notNull(value, "biomeSelector");
            return this;
        }

        /** Runs after all terrain columns have been written. */
        public Builder decorator(WorldGenerator value) {
            this.decorator = Validate.notNull(value, "decorator");
            return this;
        }

        /** Alias for {@link #decorator(WorldGenerator)}. */
        public Builder decorate(WorldGenerator value) {
            return decorator(value);
        }

        /** Alias for {@link #decorator(WorldGenerator)}. */
        public Builder feature(WorldGenerator value) {
            return decorator(value);
        }

        public SimpleWorldGenerator build() {
            if (minY >= maxY) {
                throw new IllegalArgumentException(
                        "minY must be lower than maxY: " + minY + " >= " + maxY);
            }
            if (baseHeight < minY || baseHeight > maxY) {
                throw new IllegalArgumentException(
                        "baseHeight must be inside [minY, maxY]: " + baseHeight);
            }
            if (seaLevel < minY || seaLevel > maxY) {
                throw new IllegalArgumentException(
                        "seaLevel must be inside [minY, maxY]: " + seaLevel);
            }
            return new SimpleWorldGenerator(this);
        }
    }
}
