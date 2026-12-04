package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Fired after a player's block-entity menu has been closed.
 * Observational only.
 */
public final class PlayerBlockEntityCloseEvent extends AbstractPlayerEvent {
    private final BlockEntity blockEntity;

    public PlayerBlockEntityCloseEvent(ServerPlayer player, BlockEntity blockEntity) {
        super(player, false);
        this.blockEntity = Validate.notNull(blockEntity, "blockEntity");
    }

    public BlockEntity blockEntity() {
        return blockEntity;
    }
}
