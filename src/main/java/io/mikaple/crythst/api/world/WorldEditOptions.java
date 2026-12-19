package io.mikaple.crythst.api.world;

import net.minecraft.world.level.block.Block;

/**
 * Options controlling an edit batch.
 *
 * <p>Neighbor updates, client updates, particles, sound and item drops are
 * independent switches. The default is deliberately conservative: neighbor
 * and shape/scheduled updates are off, but clients are kept in sync and
 * block-entity NBT is written when a batch supplies it. {@link #silent()}
 * additionally suppresses client updates, while {@link #noUpdates()} keeps
 * clients in sync without touching neighbors.</p>
 *
 * <p>{@code maxBlocks} caps the number of positions an editor visits in one
 * operation. {@code chunkBatch} caps how many chunk columns one operation may
 * touch, so a very tall or wide region cannot monopolise the server thread in
 * a single call. Both limits are applied while the batch is built; when either
 * is reached {@link WorldEditResult#limitReached()} is true.</p>
 *
 * @param applyNeighborUpdates request vanilla neighbor/redstone/shape updates
 * @param sendClientUpdates    send block changes to tracking clients
 * @param spawnParticles       spawn block break particles for replaced blocks
 * @param playSound            play the new block's place sound
 * @param dropItems            drop replaced blocks using vanilla loot
 * @param updateBlockEntities  load supplied block-entity NBT after placement
 * @param keepExisting         leave any non-air target block untouched
 * @param replaceAir           write air from a source snapshot when pasting
 * @param maxBlocks            maximum positions visited per operation
 * @param chunkBatch           maximum chunk columns touched per operation
 */
public record WorldEditOptions(
        boolean applyNeighborUpdates,
        boolean sendClientUpdates,
        boolean spawnParticles,
        boolean playSound,
        boolean dropItems,
        boolean updateBlockEntities,
        boolean keepExisting,
        boolean replaceAir,
        int maxBlocks,
        int chunkBatch
) {
    /** Default safety cap for one edit operation. */
    public static final int DEFAULT_MAX_BLOCKS = 1_000_000;
    /** Default chunk-column cap for one edit operation. */
    public static final int DEFAULT_CHUNK_BATCH = 256;

    /** Visible but non-neighbor-updating defaults. */
    public static final WorldEditOptions DEFAULT = new WorldEditOptions(
            false, true, false, false, false, true, false, true,
            DEFAULT_MAX_BLOCKS, DEFAULT_CHUNK_BATCH);

    public WorldEditOptions {
        if (maxBlocks < 1) {
            throw new IllegalArgumentException("maxBlocks must be at least 1: " + maxBlocks);
        }
        if (chunkBatch < 1) {
            throw new IllegalArgumentException("chunkBatch must be at least 1: " + chunkBatch);
        }
    }

    public static WorldEditOptions defaults() {
        return DEFAULT;
    }

    /**
     * Fully silent preset: no neighbor updates, no client updates, no
     * particles, sound or drops. Block-entity NBT is still preserved.
     */
    public static WorldEditOptions silent() {
        return new WorldEditOptions(false, false, false, false, false, true,
                false, true, DEFAULT_MAX_BLOCKS, DEFAULT_CHUNK_BATCH);
    }

    /**
     * No neighbor/physics updates but clients stay in sync. This is the same
     * policy as {@link #defaults()}.
     */
    public static WorldEditOptions noUpdates() {
        return DEFAULT;
    }

    /** Full vanilla-style feedback, including neighbor updates and drops. */
    public static WorldEditOptions allUpdates() {
        return new WorldEditOptions(true, true, true, true, true, true,
                false, true, DEFAULT_MAX_BLOCKS, DEFAULT_CHUNK_BATCH);
    }

    public WorldEditOptions withApplyNeighborUpdates(boolean value) {
        return new WorldEditOptions(value, sendClientUpdates, spawnParticles, playSound,
                dropItems, updateBlockEntities, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withSendClientUpdates(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, value, spawnParticles, playSound,
                dropItems, updateBlockEntities, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withSpawnParticles(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, value, playSound,
                dropItems, updateBlockEntities, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withPlaySound(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, value,
                dropItems, updateBlockEntities, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withDropItems(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                value, updateBlockEntities, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withUpdateBlockEntities(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                dropItems, value, keepExisting, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withKeepExisting(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                dropItems, updateBlockEntities, value, replaceAir, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withReplaceAir(boolean value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                dropItems, updateBlockEntities, keepExisting, value, maxBlocks, chunkBatch);
    }

    public WorldEditOptions withMaxBlocks(int value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                dropItems, updateBlockEntities, keepExisting, replaceAir, value, chunkBatch);
    }

    public WorldEditOptions withChunkBatch(int value) {
        return new WorldEditOptions(applyNeighborUpdates, sendClientUpdates, spawnParticles, playSound,
                dropItems, updateBlockEntities, keepExisting, replaceAir, maxBlocks, value);
    }

    /**
     * Vanilla flags for the built-in fallback backend.
     *
     * <p>Neighbor updates are only requested when
     * {@link #applyNeighborUpdates()} is true. Client updates are independent
     * and can be enabled without turning on neighbor updates.</p>
     */
    public int blockUpdateFlags() {
        if (applyNeighborUpdates) {
            return sendClientUpdates ? Block.UPDATE_ALL : Block.UPDATE_NEIGHBORS;
        }
        // UPDATE_NONE alone still allows Level#setBlock's recursive
        // updateNeighbourShapes/updateIndirectNeighbourShapes pass (it only
        // suppresses flags 1 and 8). UPDATE_KNOWN_SHAPE (16) is required to
        // truly disable neighbour/shape updates, including Axiom's No Updates.
        final int base = Block.UPDATE_NONE | Block.UPDATE_KNOWN_SHAPE;
        return sendClientUpdates ? base | Block.UPDATE_CLIENTS : base;
    }
}
