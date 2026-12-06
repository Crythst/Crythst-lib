package io.mikaple.crythst.mixin;

import com.mojang.math.Transformation;
import net.minecraft.world.entity.Display;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Invokes private {@code Display} setters needed by the diagnostic markers.
 */
@Mixin(Display.class)
public interface DisplayInvoker {
    @Invoker("setTransformation")
    void crythst$setTransformation(Transformation transformation);

    @Invoker("setBillboardConstraints")
    void crythst$setBillboardConstraints(Display.BillboardConstraints constraints);
}
