package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

/**
 * Fired before a player uses an item (right-click path).
 * Cancellation makes the item-use callback fail.
 */
public final class PlayerItemUseEvent extends AbstractPlayerEvent {
    private final InteractionHand hand;
    private final ItemStack stack;

    public PlayerItemUseEvent(ServerPlayer player, InteractionHand hand, ItemStack stack) {
        super(player, true);
        this.hand = Validate.notNull(hand, "hand");
        this.stack = Validate.notNull(stack, "stack").copy();
    }

    public InteractionHand hand() {
        return hand;
    }

    public ItemStack stack() {
        return stack;
    }
}
