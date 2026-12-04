package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player stops sleeping.
 * Observational only.
 */
public final class PlayerWakeEvent extends AbstractPlayerEvent {
    private final BlockPos bed;

    public PlayerWakeEvent(ServerPlayer player, BlockPos bed) {
        super(player, false);
        this.bed = Validate.notNull(bed, "bed");
    }

    public BlockPos bed() {
        return bed;
    }
}
