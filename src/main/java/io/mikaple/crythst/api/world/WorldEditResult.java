package io.mikaple.crythst.api.world;

/**
 * Immutable statistics for one world edit operation.
 *
 * <p>{@code visited} counts block positions the editor considered, including
 * positions skipped because they already held the requested state, because
 * {@link WorldEditOptions#keepExisting()} protected them, or because a source
 * snapshot contained air while {@link WorldEditOptions#replaceAir()} was
 * false. {@code changed} is the number of positions the backend reports as
 * successfully written. {@code failed} counts write or block-entity load
 * failures. {@code limitReached} means {@code maxBlocks}, {@code chunkBatch}
 * or a backend limit stopped the operation early.</p>
 *
 * @param changed      positions successfully written
 * @param visited      positions considered
 * @param skipped      positions intentionally left unchanged
 * @param failed       positions that could not be written or loaded
 * @param elapsedNanos wall-clock duration of the operation
 * @param limitReached whether a configured cap stopped the operation
 */
public record WorldEditResult(
        long changed,
        long visited,
        long skipped,
        long failed,
        long elapsedNanos,
        boolean limitReached
) {
    public static final WorldEditResult EMPTY = new WorldEditResult(0, 0, 0, 0, 0, false);

    public WorldEditResult {
        if (changed < 0 || visited < 0 || skipped < 0 || failed < 0 || elapsedNanos < 0) {
            throw new IllegalArgumentException("world edit counters must not be negative");
        }
    }

    public static WorldEditResult empty() {
        return EMPTY;
    }

    public double elapsedMillis() {
        return elapsedNanos / 1_000_000.0;
    }

    public boolean success() {
        return failed == 0;
    }

    /** One-line command-friendly summary. */
    public String summary() {
        return "changed=" + changed + " visited=" + visited + " skipped=" + skipped
                + " failed=" + failed
                + " elapsed=" + String.format(java.util.Locale.ROOT, "%.2fms", elapsedMillis())
                + (limitReached ? " limit-reached" : "");
    }
}
