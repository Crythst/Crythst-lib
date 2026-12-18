package io.mikaple.crythst.mixin;

import net.minecraft.world.level.block.piston.PistonMovingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Access to moving-piston progress fields for subtick client sync. */
@Mixin(PistonMovingBlockEntity.class)
public interface PistonMovingBlockEntityAccessor {
    @Accessor("progress")
    float crythst$progress();

    @Accessor("progressO")
    float crythst$progressO();

    @Accessor("progressO")
    void crythst$setProgressO(float progress);
}
