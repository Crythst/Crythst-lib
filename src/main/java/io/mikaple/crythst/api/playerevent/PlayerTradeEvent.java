package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player takes a villager trade result.
 * Observational only.
 */
public final class PlayerTradeEvent extends AbstractPlayerEvent {
    private final ItemStack result;

    public PlayerTradeEvent(ServerPlayer player, ItemStack result) {
        super(player, false);
        this.result = Validate.notNull(result, "result").copy();
    }

    public ItemStack result() {
        return result;
    }
}
