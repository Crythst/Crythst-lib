package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * Fired before a player opens a block-entity menu (chest, furnace, ...).
 * Cancellation makes the open request return {@code OptionalInt.empty()}.
 */
public final class PlayerBlockEntityOpenEvent extends AbstractPlayerEvent {
    private final BlockEntity blockEntity;
    private final Component title;

    public PlayerBlockEntityOpenEvent(ServerPlayer player, BlockEntity blockEntity, Component title) {
        super(player, true);
        this.blockEntity = Validate.notNull(blockEntity, "blockEntity");
        this.title = Validate.notNull(title, "title");
    }

    public BlockEntity blockEntity() {
        return blockEntity;
    }

    public Component title() {
        return title;
    }
}
