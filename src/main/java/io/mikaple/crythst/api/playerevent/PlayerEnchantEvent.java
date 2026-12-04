package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player pays for an enchantment.
 * Observational only.
 */
public final class PlayerEnchantEvent extends AbstractPlayerEvent {
    private final ItemStack stack;
    private final int cost;

    public PlayerEnchantEvent(ServerPlayer player, ItemStack stack, int cost) {
        super(player, false);
        this.stack = Validate.notNull(stack, "stack").copy();
        this.cost = cost;
    }

    public ItemStack stack() {
        return stack;
    }

    public int cost() {
        return cost;
    }
}
