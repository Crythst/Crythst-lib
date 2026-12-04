package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Fired before a block item is used on a block.
 * Cancellation makes the use callback fail, preventing placement. The event is
 * also fired for placements that vanilla would reject later.
 */
public final class PlayerBlockPlaceEvent extends AbstractPlayerEvent {
    private final BlockPos pos;
    private final Direction face;
    private final InteractionHand hand;
    private final ItemStack stack;
    private final BlockHitResult hitResult;

    public PlayerBlockPlaceEvent(ServerPlayer player, ServerLevel level, BlockPos pos, Direction face, InteractionHand hand, ItemStack stack, BlockHitResult hitResult) {
        super(player, level, true);
        this.pos = Validate.notNull(pos, "pos");
        this.face = Validate.notNull(face, "face");
        this.hand = Validate.notNull(hand, "hand");
        this.stack = Validate.notNull(stack, "stack").copy();
        this.hitResult = Validate.notNull(hitResult, "hitResult");
    }

    public BlockPos pos() {
        return pos;
    }

    public Direction face() {
        return face;
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack stack() {
        return stack;
    }

    public BlockHitResult hitResult() {
        return hitResult;
    }
}
