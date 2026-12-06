package io.mikaple.crythst.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Invokes the private {@code Display#setTransformation}. Block-micro markers
 * use a slightly enlarged transformation so the translucent block encloses the
 * updated block instead of being hidden inside it.
 */
@Mixin(Display.class)
public interface DisplayInvoker {
    @Invoker("setTransformation")
    void crythst$setTransformation(Transformation transformation);
}
