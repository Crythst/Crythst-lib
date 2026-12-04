package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired before a player's experience level changes by a delta.
 * Cancellation prevents that level change. When it happens as part of an XP
 * gain the caller may still have already applied the point total.
 */
public final class PlayerLevelChangeEvent extends AbstractPlayerEvent {
    private final int delta;
    private final int oldLevel;
    private final int newLevel;

    public PlayerLevelChangeEvent(ServerPlayer player, int delta, int oldLevel, int newLevel) {
        super(player, true);
        this.delta = delta;
        this.oldLevel = oldLevel;
        this.newLevel = newLevel;
    }

    public int delta() {
        return delta;
    }

    public int oldLevel() {
        return oldLevel;
    }

    public int newLevel() {
        return newLevel;
    }
}
