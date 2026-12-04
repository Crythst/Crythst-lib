package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerBlockEntityOpenEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.integration.minecraft.playerevent.PlayerMenuTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.OptionalInt;

/**
 * Fires before a block-entity menu opens. Cancellation returns
 * {@code OptionalInt.empty()}, which makes vanilla treat the open as failed.
 * The tracker remembers successful opens for the close event.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMenuOpenMixin {
    @Inject(
            method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$menuOpen(MenuProvider provider,
                                  CallbackInfoReturnable<OptionalInt> callback) {
        if (!(provider instanceof BlockEntity blockEntity)) {
            return;
        }
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (!PlayerEvents.fire(new PlayerBlockEntityOpenEvent(
                player, blockEntity, provider.getDisplayName()))) {
            callback.setReturnValue(OptionalInt.empty());
        }
    }

    @Inject(
            method = "openMenu(Lnet/minecraft/world/MenuProvider;)Ljava/util/OptionalInt;",
            at = @At("RETURN")
    )
    private void crythst$menuOpened(MenuProvider provider,
                                    CallbackInfoReturnable<OptionalInt> callback) {
        if (provider instanceof BlockEntity blockEntity && callback.getReturnValue().isPresent()) {
            PlayerMenuTracker.opened((ServerPlayer) (Object) this, blockEntity);
        }
    }
}
