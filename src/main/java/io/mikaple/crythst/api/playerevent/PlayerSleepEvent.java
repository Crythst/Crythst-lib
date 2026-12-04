package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player starts sleeping in a bed.
 * Observational only.
 */
public final class PlayerSleepEvent extends AbstractPlayerEvent {
    private final BlockPos bed;

    public PlayerSleepEvent(ServerPlayer player, BlockPos bed) {
        super(player, false);
        this.bed = Validate.notNull(bed, "bed");
    }

    public BlockPos bed() {
        return bed;
    }
}
