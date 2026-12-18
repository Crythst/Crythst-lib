package io.mikaple.crythst.mixin.playerevent;

import com.mojang.brigadier.ParseResults;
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
            method = "performCommand(Lcom/mojang/brigadier/ParseResults;Ljava/lang/String;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$command(ParseResults<CommandSourceStack> parsed,
                                 String command, CallbackInfo callback) {
        final CommandSourceStack source = parsed.getContext().getSource();
        final ServerPlayer player = source.getPlayer();
        if (player != null
                && !PlayerEvents.fire(new PlayerCommandEvent(player, command, source))) {
            callback.cancel();
        }
    }
}
