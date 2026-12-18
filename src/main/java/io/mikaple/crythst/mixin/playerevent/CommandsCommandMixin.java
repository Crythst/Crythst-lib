package io.mikaple.crythst.mixin.playerevent;

import net.minecraft.commands.ParseBox;
import io.mikaple.crythst.api.playerevent.PlayerCommandEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires before a parsed command executes from a player source. Cancellation
 * prevents execution, including commands triggered by signs or other player
 * command sources.
 */
@Mixin(Commands.class)
public abstract class CommandsCommandMixin {
    @Inject(
            method = "performCommand(Lnet/minecraft/commands/CommandSourceStack;"
                    + "Lnet/minecraft/commands/ParseBox$Result;Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private static void crythst$command(CommandSourceStack source, ParseBox.Result parsed,
                                        String command, CallbackInfo callback) {
        final ServerPlayer player = source.getPlayer();
        if (player != null
                && !PlayerEvents.fire(new PlayerCommandEvent(player, command, source))) {
            callback.cancel();
        }
    }
}
