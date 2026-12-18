package io.mikaple.crythst.integration.minecraft.worldgen;

import com.mojang.serialization.MapCodec;
import io.mikaple.crythst.api.worldgen.SimpleWorldGenerator;
import io.mikaple.crythst.api.worldgen.WorldGenRegistry;
import io.mikaple.crythst.api.worldgen.WorldGenSettings;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrythstChunkGeneratorCodecTest {
    private static final Identifier FAKE_BIOME_SOURCE_ID =
            Identifier.parse("test:fake_biome_source");

    private static MapCodec<FakeBiomeSource> fakeBiomeSourceCodec;
    private BiomeSource biomeSource;
    private WorldGenSettings settings;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        fakeBiomeSourceCodec = MapCodec.unit(new FakeBiomeSource());
    }

    @BeforeEach
    void prepareRegistry() {
        // Built-in registries are frozen by Bootstrap in a plain JVM. Fabric's
        // registry-sync mixin delays that freeze so normal mod initializers can
        // still register; this test does the equivalent locally.
        unfreeze(BuiltInRegistries.CHUNK_GENERATOR);
        unfreeze(BuiltInRegistries.BIOME_SOURCE);
        WorldGenModule.register();
        ensureBound(BuiltInRegistries.CHUNK_GENERATOR,
                CrythstChunkGenerator.ID, CrythstChunkGenerator.CODEC);
        WorldGenRegistry.registerIfAbsent(SimpleWorldGenerator.DEFAULT_ID,
                SimpleWorldGenerator.FACTORY);
        registerAndBind(BuiltInRegistries.BIOME_SOURCE,
                FAKE_BIOME_SOURCE_ID, fakeBiomeSourceCodec);
        this.biomeSource = new FakeBiomeSource();
        this.settings = WorldGenSettings.EMPTY
                .withInt(SimpleWorldGenerator.KEY_MIN_Y, -64)
                .withInt(SimpleWorldGenerator.KEY_HEIGHT, 384)
                .withInt(SimpleWorldGenerator.KEY_SEA_LEVEL, 63)
                .withInt(SimpleWorldGenerator.KEY_BASE_HEIGHT, 64)
                .withInt(SimpleWorldGenerator.KEY_HEIGHT_VARIATION, 8)
                .withString(SimpleWorldGenerator.KEY_BASE_BLOCK, "minecraft:stone")
                .withString(SimpleWorldGenerator.KEY_FILLER_BLOCK, "minecraft:dirt")
                .withString(SimpleWorldGenerator.KEY_SURFACE_BLOCK, "minecraft:grass_block");
    }

    @Test
    void chunkGeneratorCodecRoundTrips() {
        final CrythstChunkGenerator original = new CrythstChunkGenerator(
                biomeSource, SimpleWorldGenerator.DEFAULT_ID, settings);

        final CompoundTag encoded = (CompoundTag) CrythstChunkGenerator.CODEC.codec()
                .encodeStart(NbtOps.INSTANCE, original)
                .getOrThrow();
        final CrythstChunkGenerator decoded = CrythstChunkGenerator.CODEC.codec()
                .parse(NbtOps.INSTANCE, encoded)
                .getOrThrow();

        assertEquals(SimpleWorldGenerator.DEFAULT_ID, decoded.generatorId());
        assertEquals(settings, decoded.settings());
        assertEquals(-64, decoded.getMinY());
        assertEquals(384, decoded.getGenDepth());
        assertEquals(63, decoded.getSeaLevel());
        assertEquals(original.toString(), decoded.toString());
    }

    @Test
    void datapackTypeFieldDispatchesToTheRegisteredCodec() {
        final CrythstChunkGenerator original = new CrythstChunkGenerator(
                biomeSource, SimpleWorldGenerator.DEFAULT_ID, settings);
        final CompoundTag encoded = (CompoundTag) CrythstChunkGenerator.CODEC.codec()
                .encodeStart(NbtOps.INSTANCE, original)
                .getOrThrow();
        encoded.putString("type", CrythstChunkGenerator.ID.toString());

        assertTrue(BuiltInRegistries.CHUNK_GENERATOR.containsKey(CrythstChunkGenerator.ID));
        final ChunkGenerator decoded = ChunkGenerator.CODEC
                .parse(NbtOps.INSTANCE, encoded)
                .getOrThrow();

        assertInstanceOf(CrythstChunkGenerator.class, decoded);
        assertEquals(384, decoded.getGenDepth());
        assertEquals(-64, decoded.getMinY());
    }

    @Test
    void moduleActivationIsIdempotent() {
        assertDoesNotThrow(WorldGenModule::register);
        assertDoesNotThrow(WorldGenModule::register);
        assertTrue(WorldGenModule.registered());
    }

    private static void unfreeze(Registry<?> registry) {
        if (!(registry instanceof MappedRegistry<?> mapped)) {
            return;
        }
        try {
            final java.lang.reflect.Field frozen = MappedRegistry.class.getDeclaredField("frozen");
            frozen.setAccessible(true);
            frozen.setBoolean(mapped, false);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not unfreeze test registry", failure);
        }
    }

    /**
     * Registers into an already-frozen test registry and binds the holder value
     * that Fabric's delayed-freeze mixin would normally bind for us.
     */
    private static <T> void registerAndBind(Registry<T> registry, Identifier id, T value) {
        if (registry.containsKey(id)) {
            bindExisting(registry, id, value);
            return;
        }
        final Holder.Reference<T> holder = Registry.registerForHolder(registry, id, value);
        bind(holder, value);
    }

    private static <T> void ensureBound(Registry<T> registry, Identifier id, T value) {
        if (!registry.containsKey(id)) {
            registerAndBind(registry, id, value);
        } else {
            bindExisting(registry, id, value);
        }
    }

    private static <T> void bindExisting(Registry<T> registry, Identifier id, T value) {
        registry.get(id).ifPresent(holder -> bind(holder, value));
    }

    private static <T> void bind(Holder.Reference<T> holder, T value) {
        try {
            final java.lang.reflect.Method bindValue =
                    Holder.Reference.class.getDeclaredMethod("bindValue", Object.class);
            bindValue.setAccessible(true);
            bindValue.invoke(holder, value);
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not bind test registry holder", failure);
        }
    }

    /** Biome source with no data fields, used to exercise the codec only. */
    private static final class FakeBiomeSource extends BiomeSource {
        @Override
        protected MapCodec<? extends BiomeSource> codec() {
            return fakeBiomeSourceCodec;
        }

        @Override
        protected Stream<Holder<Biome>> collectPossibleBiomes() {
            return Stream.empty();
        }

        @Override
        public NoiseBiomeResolver createResolver(Climate.Sampler sampler) {
            return (x, y, z) -> null;
        }
    }
}
