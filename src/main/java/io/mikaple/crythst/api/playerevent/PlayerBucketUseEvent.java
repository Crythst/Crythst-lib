package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a bucket is used.
 * Cancellation prevents the bucket action. {@code hitResult} is {@code null}
 * when the bucket was used on air.
 */
public final class PlayerBucketUseEvent extends AbstractPlayerEvent {
    private final InteractionHand hand;
    private final ItemStack stack;
    private final @Nullable BlockHitResult hitResult;

    public PlayerBucketUseEvent(ServerPlayer player, InteractionHand hand, ItemStack stack, BlockHitResult hitResult) {
        super(player, true);
        this.hand = Validate.notNull(hand, "hand");
        this.stack = Validate.notNull(stack, "stack").copy();
        this.hitResult = hitResult;
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack stack() {
        return stack;
    }

    public @Nullable BlockHitResult hitResult() {
        return hitResult;
    }
}
