package io.mikaple.crythst.mixin;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

/**
 * Access to the level-wide block-entity ticker bookkeeping.
 *
 * <p>Controlled region ticks read the same global list order that vanilla
 * {@code Level#tickBlockEntities} uses (never a chunk-local hash map, whose
 * iteration order depends on block coordinates).</p>
 */
@Mixin(Level.class)
public interface LevelBlockEntityTickerAccessor {
    @Accessor("blockEntityTickers")
    List<TickingBlockEntity> crythst$blockEntityTickers();

    @Accessor("pendingBlockEntityTickers")
    List<TickingBlockEntity> crythst$pendingBlockEntityTickers();

    @Accessor("tickingBlockEntities")
    boolean crythst$tickingBlockEntities();

    @Accessor("tickingBlockEntities")
    void crythst$setTickingBlockEntities(boolean ticking);
}
