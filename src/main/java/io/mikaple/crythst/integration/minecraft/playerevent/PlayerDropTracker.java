package io.mikaple.crythst.integration.minecraft.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Suppresses the inner {@code drop(ItemStack, ...)} event when the outer
 * {@code drop(boolean)} has already reported the selected-stack drop.
 *
 * <p>Vanilla removes the stack from the inventory before calling
 * {@code drop(ItemStack, ...)}. Cancelling at that inner point would delete
 * the item, so the outer method must be the cancellation point and the inner
 * callback is skipped for the same synchronous call.</p>
 */
public final class PlayerDropTracker {
    private static final ThreadLocal<ServerPlayer> SUPPRESSED = new ThreadLocal<>();

    private PlayerDropTracker() {
    }

    public static void begin(ServerPlayer player) {
        SUPPRESSED.set(player);
    }

    /** Returns {@code true} when this inner drop belongs to the outer call. */
    public static boolean consume(ServerPlayer player) {
        if (SUPPRESSED.get() == player) {
            SUPPRESSED.remove();
            return true;
        }
        return false;
    }

    /** Clears the marker if the outer call did not reach the inner callback. */
    public static void end(ServerPlayer player) {
        if (SUPPRESSED.get() == player) {
            SUPPRESSED.remove();
        }
    }

    public static void clear() {
        SUPPRESSED.remove();
    }
}
