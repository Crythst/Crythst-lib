package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired before a player turns farmland back into dirt by falling on it.
 * Cancellation keeps the farmland intact.
 */
public final class PlayerFarmlandTrampleEvent extends AbstractPlayerEvent {
    private final BlockPos pos;

    public PlayerFarmlandTrampleEvent(ServerPlayer player, BlockPos pos) {
        super(player, true);
        this.pos = Validate.notNull(pos, "pos");
    }

    public BlockPos pos() {
        return pos;
    }
}
