package io.mikaple.crythst.integration.minecraft.playerevent;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Tracks which block-entity menu each player opened, so the close event can
 * report the same block entity. Server-thread only; the weak keys avoid
 * retaining disconnected players.
 */
public final class PlayerMenuTracker {
    private static final Map<ServerPlayer, BlockEntity> OPEN = new WeakHashMap<>();

    private PlayerMenuTracker() {
    }

    public static void opened(ServerPlayer player, BlockEntity blockEntity) {
        synchronized (OPEN) {
            OPEN.put(player, blockEntity);
        }
    }

    /** Removes and returns the tracked block entity, or {@code null}. */
    public static BlockEntity close(ServerPlayer player) {
        synchronized (OPEN) {
            return OPEN.remove(player);
        }
    }

    public static BlockEntity peek(ServerPlayer player) {
        synchronized (OPEN) {
            return OPEN.get(player);
        }
    }

    public static void clear() {
        synchronized (OPEN) {
            OPEN.clear();
        }
    }
}
