package io.mikaple.crythst.api.world;

import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * Pluggable bulk block writer used by the world runtime.
 *
 * <p>A backend is the only component allowed to perform the actual block
 * writes. Crythst ships a vanilla fallback
 * ({@link VanillaWorldEditBackend}) and discovers faster native
 * implementations through {@link WorldEditBackendProvider}. This keeps
 * one-way coupling: an optional native module depends on this API and
 * registers itself; Crythst never depends on that module.</p>
 *
 * <h2>Contract</h2>
 * <ul>
 *   <li><strong>Server thread only.</strong> {@link #apply} is called on the
 *       server thread and must not schedule writes on another thread without
 *       re-entering the server thread.</li>
 *   <li><strong>Respect options.</strong> Never request neighbor updates when
 *       {@link WorldEditOptions#applyNeighborUpdates()} is false, never send
 *       client updates when {@link WorldEditOptions#sendClientUpdates()} is
 *       false, and never spawn particles, play sounds or drop items unless the
 *       corresponding flag is true.</li>
 *   <li><strong>Preserve block entities.</strong> When
 *       {@link WorldEditOptions#updateBlockEntities()} is true, load the
 *       supplied NBT after placing the state and mark the block entity
 *       changed. When it is false, do not write that NBT.</li>
 *   <li><strong>Accurate accounting.</strong> Return changed, visited, skipped
 *       and failed counts for the batch. {@code visited} should normally equal
 *       the number of changes considered (including skipped ones), and the
 *       result's elapsed time should cover the write pass.</li>
 *   <li><strong>Bounded work.</strong> Apply at most
 *       {@link WorldEditOptions#maxBlocks()} positions and honour
 *       {@link WorldEditOptions#chunkBatch()} as a chunk-column budget. Set
 *       {@link WorldEditResult#limitReached()} when a cap stops the batch.</li>
 *   <li><strong>No hidden physics.</strong> A backend must not create physics
 *       structures, call Crythst's structure APIs, or invoke vanilla
 *       {@code destroyBlock}; drops and feedback are controlled by options.</li>
 * </ul>
 *
 * <p>The change list is immutable and already filtered by the editor
 * (keep-existing, air-source and no-op positions were removed). Implementations
 * may nevertheless re-check the live state. Native backends may coalesce
 * adjacent changes into chunk/section writes.</p>
 */
public interface WorldEditBackend {
    /** Stable identifier, for example {@code "vanilla"} or {@code "crythst-boost"}. */
    String id();

    /** Whether this backend can currently run on the server. */
    boolean available();

    /**
     * Applies one batch.
     *
     * @param level   target server level
     * @param changes immutable absolute block changes
     * @param options edit options that must be respected
     * @return statistics for this batch
     */
    WorldEditResult apply(ServerLevel level, List<BlockChange> changes, WorldEditOptions options);

    /** Human-readable description for logs and {@code /world backend}. */
    default String description() {
        return id();
    }
}
