package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;

/**
 * Fired when a player retrieves a fishing hook.
 * Observational only.
 */
public final class PlayerFishEvent extends AbstractPlayerEvent {
    private final FishingHook hook;
    private final ItemStack item;

    public PlayerFishEvent(ServerPlayer player, FishingHook hook, ItemStack item) {
        super(player, false);
        this.hook = Validate.notNull(hook, "hook");
        this.item = Validate.notNull(item, "item").copy();
    }

    public FishingHook hook() {
        return hook;
    }

    public ItemStack item() {
        return item;
    }
}
