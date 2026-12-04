package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player takes a crafting result.
 * Observational only; the result stack has already been removed from the slot
 * when this event runs.
 */
public final class PlayerCraftEvent extends AbstractPlayerEvent {
    private final ItemStack result;

    public PlayerCraftEvent(ServerPlayer player, ItemStack result) {
        super(player, false);
        this.result = Validate.notNull(result, "result").copy();
    }

    public ItemStack result() {
        return result;
    }
}
