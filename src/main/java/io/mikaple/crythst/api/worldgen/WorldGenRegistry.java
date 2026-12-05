package io.mikaple.crythst.api.worldgen;

import net.minecraft.resources.Identifier;
import net.minecraft.world.level.biome.BiomeSource;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Process-wide registry of {@link WorldGenFactory world generator factories}.
 *
 * <p>A mod registers its terrain id during initialisation, then a datapack
 * dimension references that id from a {@code crythst:simple} chunk
 * generator:</p>
 *
 * <pre>{@code
 * WorldGenRegistry.register(Identifier.parse("example:islands"),
 *         (id, settings, biomeSource, seed) ->
 *                 SimpleWorldGenerator.fromSettings(settings));
 * }</pre>
 *
 * <p>The registry is safe for concurrent registration and lookup. Registration
 * is intended to happen before worlds load; the chunk generator resolves
 * factories lazily, so a mod may also register from a later initializer as
 * long as it happens before the dimension is generated.</p>
 */
public final class WorldGenRegistry {
    private static final ConcurrentMap<Identifier, WorldGenFactory> FACTORIES =
            new ConcurrentHashMap<>();

    private WorldGenRegistry() {
    }

    /**
     * Registers a factory.
     *
     * @throws IllegalArgumentException when the id is already registered
     */
    public static void register(Identifier id, WorldGenFactory factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        final WorldGenFactory previous = FACTORIES.putIfAbsent(id, factory);
        if (previous != null) {
            throw new IllegalArgumentException("World generator already registered: " + id);
        }
    }

    /**
     * Registers a factory unless the id is already present.
     *
     * @return true when this call installed the factory
     */
    public static boolean registerIfAbsent(Identifier id, WorldGenFactory factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        return FACTORIES.putIfAbsent(id, factory) == null;
    }

    public static boolean contains(Identifier id) {
        return id != null && FACTORIES.containsKey(id);
    }

    public static Optional<WorldGenFactory> find(Identifier id) {
        return id == null ? Optional.empty() : Optional.ofNullable(FACTORIES.get(id));
    }

    /**
     * Creates a generator instance from a registered factory.
     *
     * @throws IllegalArgumentException when no factory is registered for the id
     */
    public static WorldGenerator create(Identifier id,
                                        WorldGenSettings settings,
                                        BiomeSource biomeSource,
                                        long seed) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(settings, "settings");
        Objects.requireNonNull(biomeSource, "biomeSource");
        final WorldGenFactory factory = FACTORIES.get(id);
        if (factory == null) {
            throw new IllegalArgumentException(
                    "No world generator registered for '" + id + "'. Registered ids: " + ids());
        }
        return Objects.requireNonNull(
                factory.create(id, settings, biomeSource, seed),
                "factory returned null for " + id);
    }

    /** Immutable snapshot of registered ids. */
    public static Set<Identifier> ids() {
        return Collections.unmodifiableSet(new LinkedHashSet<>(FACTORIES.keySet()));
    }

    /** Removes every registration. Tests only. */
    public static void clearForTests() {
        FACTORIES.clear();
    }
}
