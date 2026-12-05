package io.mikaple.crythst.api.worldgen;

/**
 * Generates the terrain of one chunk.
 *
 * <p>Implementations are invoked once per chunk during the vanilla terrain
 * generation step. The supplied {@link WorldGenContext} owns the current chunk
 * and exposes local block-coordinate writes, deterministic random values and
 * the level seed. Implementations must not touch client classes and should
 * only use the context for world access.</p>
 *
 * <p>A generator is intentionally stateless with respect to chunk position:
 * the same generator instance can be used by concurrent chunk workers. Any
 * state derived from the level seed must either be immutable or synchronised
 * by the implementation.</p>
 *
 * @see SimpleWorldGenerator
 * @see WorldGenRegistry
 */
@FunctionalInterface
public interface WorldGenerator {
    /** Fills the chunk described by {@code context}. */
    void generate(WorldGenContext context);
}
