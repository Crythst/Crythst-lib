package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player picks up an item entity.
 * Observational only; the item has already been merged into the inventory.
 */
public final class PlayerItemPickupEvent extends AbstractPlayerEvent {
    private final ItemEntity itemEntity;
    private final ItemStack stack;

    public PlayerItemPickupEvent(ServerPlayer player, ItemEntity itemEntity, ItemStack stack) {
        super(player, false);
        this.itemEntity = Validate.notNull(itemEntity, "itemEntity");
        this.stack = Validate.notNull(stack, "stack").copy();
    }

    public ItemEntity itemEntity() {
        return itemEntity;
    }

    public ItemStack stack() {
        return stack;
    }
}
