package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerInventoryClickEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires before a container-menu click is processed. Cancellation drops the
 * click; vanilla's normal menu synchronisation corrects the client.
 */
@Mixin(AbstractContainerMenu.class)
public abstract class AbstractContainerMenuClickMixin {
    @Inject(
            method = "clicked(IILnet/minecraft/world/inventory/ContainerInput;"
                    + "Lnet/minecraft/world/entity/player/Player;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$inventoryClick(int slotId, int button, ContainerInput input,
                                        Player player, CallbackInfo callback) {
        if (!(player instanceof ServerPlayer serverPlayer)) {
            return;
        }
        final AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        final @Nullable Slot slot = slotId >= 0 && slotId < menu.slots.size()
                ? menu.getSlot(slotId) : null;
        final ItemStack carried = menu.getCarried();
        if (!PlayerEvents.fire(new PlayerInventoryClickEvent(
                serverPlayer, menu, slotId, button, input, slot, carried))) {
            callback.cancel();
        }
    }
}
