package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player finishes using an item (food, potion, bow draw, ...).
 * Observational only.
 */
public final class PlayerItemUseFinishEvent extends AbstractPlayerEvent {
    private final ItemStack stack;

    public PlayerItemUseFinishEvent(ServerPlayer player, ItemStack stack) {
        super(player, false);
        this.stack = Validate.notNull(stack, "stack").copy();
    }

    public ItemStack stack() {
        return stack;
    }
}
