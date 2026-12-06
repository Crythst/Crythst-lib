package io.mikaple.crythst.mixin;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Invokes the private {@code TextDisplay#setText}. Block-micro markers use a
 * text display above each glass shell so vanilla clients also see the update
 * type and sequence.
 */
@Mixin(Display.TextDisplay.class)
public interface TextDisplayInvoker {
    @Invoker("setText")
    void crythst$setText(Component text);
}
