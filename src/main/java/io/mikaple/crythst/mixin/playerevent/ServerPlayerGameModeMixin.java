package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerGameModeChangeEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.level.GameType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fires before the game mode changes. Cancellation returns {@code false} from
 * vanilla's change method, so every caller (commands, spectator, portals) sees
 * a rejected change.
 */
@Mixin(ServerPlayerGameMode.class)
public abstract class ServerPlayerGameModeMixin {
    @Shadow
    @Final
    protected ServerPlayer player;

    @Inject(method = "changeGameModeForPlayer", at = @At("HEAD"), cancellable = true)
    private void crythst$gameModeChange(GameType gameType,
                                        CallbackInfoReturnable<Boolean> callback) {
        final GameType previous = ((ServerPlayerGameMode) (Object) this).getGameModeForPlayer();
        if (previous == gameType) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerGameModeChangeEvent(player, previous, gameType))) {
            callback.setReturnValue(false);
        }
    }
}
