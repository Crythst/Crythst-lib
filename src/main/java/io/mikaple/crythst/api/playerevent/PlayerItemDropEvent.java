package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Fired before a player drops an item stack.
 * Cancellation prevents the drop and leaves the stack in the inventory.
 */
public final class PlayerItemDropEvent extends AbstractPlayerEvent {
    private final ItemStack stack;
    private final boolean dropAround;

    public PlayerItemDropEvent(ServerPlayer player, ItemStack stack, boolean dropAround) {
        super(player, true);
        this.stack = Validate.notNull(stack, "stack").copy();
        this.dropAround = dropAround;
    }

    public ItemStack stack() {
        return stack;
    }

    public boolean dropAround() {
        return dropAround;
    }
}
