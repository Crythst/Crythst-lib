package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a player breaks a block.
 * Cancellation prevents the block break entirely.
 */
public final class PlayerBlockBreakEvent extends AbstractPlayerEvent {
    private final BlockPos pos;
    private final BlockState state;
    private final @Nullable BlockEntity blockEntity;

    public PlayerBlockBreakEvent(ServerPlayer player, ServerLevel level, BlockPos pos, BlockState state, BlockEntity blockEntity) {
        super(player, level, true);
        this.pos = Validate.notNull(pos, "pos");
        this.state = Validate.notNull(state, "state");
        this.blockEntity = blockEntity;
    }

    public BlockPos pos() {
        return pos;
    }

    public BlockState state() {
        return state;
    }

    public @Nullable BlockEntity blockEntity() {
        return blockEntity;
    }
}
