package io.mikaple.crythst.api.worldgen;

import com.mojang.serialization.MapCodec;
import net.minecraft.SharedConstants;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.BiomeSource;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.NoiseBiomeResolver;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldGenRegistryTest {
    private static BiomeSource fakeBiomeSource;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        fakeBiomeSource = new FakeBiomeSource();
    }

    @Test
    void factoriesCanBeRegisteredLookedUpAndCreated() {
        final Identifier id = Identifier.parse("test:registry_create");
        final WorldGenFactory factory = (actualId, settings, biomeSource, seed) -> {
            assertEquals(id, actualId);
            assertEquals(42L, seed);
            assertEquals("custom", settings.getString("name", ""));
            return context -> { };
        };

        WorldGenRegistry.register(id, factory);

        assertTrue(WorldGenRegistry.contains(id));
        assertTrue(WorldGenRegistry.find(id).isPresent());
        final WorldGenerator generator = WorldGenRegistry.create(id,
                WorldGenSettings.EMPTY.withString("name", "custom"),
                fakeBiomeSource, 42L);
        assertNotNull(generator);
        assertTrue(WorldGenRegistry.ids().contains(id));
    }

    @Test
    void duplicateIdsAreRejected() {
        final Identifier id = Identifier.parse("test:registry_duplicate");
        WorldGenRegistry.register(id, (actualId, settings, source, seed) -> context -> { });

        assertThrows(IllegalArgumentException.class,
                () -> WorldGenRegistry.register(id,
                        (actualId, settings, source, seed) -> context -> { }));
    }

    @Test
    void missingIdsFailWithAUsefulMessage() {
        final Identifier id = Identifier.parse("test:registry_missing");
        final IllegalArgumentException failure = assertThrows(IllegalArgumentException.class,
                () -> WorldGenRegistry.create(id, WorldGenSettings.EMPTY, fakeBiomeSource, 0L));

        assertTrue(failure.getMessage().contains(id.toString()));
    }

    @Test
    void registerIfAbsentIsIdempotentAndDoesNotReplaceAnExistingFactory() {
        final Identifier id = Identifier.parse("test:registry_absent");
        final WorldGenFactory first = (actualId, settings, source, seed) -> context -> { };
        final WorldGenFactory second = (actualId, settings, source, seed) -> context -> { };

        assertTrue(WorldGenRegistry.registerIfAbsent(id, first));
        assertFalse(WorldGenRegistry.registerIfAbsent(id, second));
        assertEquals(first, WorldGenRegistry.find(id).orElseThrow());
    }

    @Test
    void concurrentCreationIsSafe() throws Exception {
        final Identifier id = Identifier.parse("test:registry_concurrent");
        WorldGenRegistry.register(id, (actualId, settings, source, seed) ->
                context -> { });

        final ExecutorService executor = Executors.newFixedThreadPool(4);
        try {
            final List<Callable<WorldGenerator>> tasks = new ArrayList<>();
            for (int i = 0; i < 64; i++) {
                final long seed = i;
                tasks.add(() -> WorldGenRegistry.create(id,
                        WorldGenSettings.EMPTY, fakeBiomeSource, seed));
            }
            final List<Future<WorldGenerator>> futures = executor.invokeAll(tasks);
            for (Future<WorldGenerator> future : futures) {
                assertNotNull(future.get());
            }
        } finally {
            executor.shutdownNow();
        }
    }

    private static final class FakeBiomeSource extends BiomeSource {
        @Override
        protected MapCodec<? extends BiomeSource> codec() {
            throw new UnsupportedOperationException("test fake");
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
