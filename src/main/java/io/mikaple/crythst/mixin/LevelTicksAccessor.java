package io.mikaple.crythst.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * Read-only access to the per-chunk containers of a level tick queue.
 *
 * <p>Used by the block-micro scanner to enumerate pending scheduled ticks
 * without draining or reordering the vanilla queues.</p>
 */
@Mixin(LevelTicks.class)
public interface LevelTicksAccessor {
    @Accessor("allContainers")
    Long2ObjectMap<LevelChunkTicks<?>> crythst$allContainers();
}
