package io.mikaple.crythst.mixin.client.region;

import io.mikaple.crythst.client.region.ClientRegionAnimationClock;
import io.mikaple.crythst.client.region.ClientRegionTickCache;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Replaces the extracted animation age with the region animation clock.
 *
 * <p>This runs after vanilla extraction, so positions, rotations, items and
 * name tags are untouched. Only visual animation time (and living walk speed)
 * is adjusted. Players always keep vanilla animation.</p>
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherRegionMixin {
    @Inject(method = "extractEntity", at = @At("RETURN"))
    private void crythst$applyRegionAnimation(Entity entity, float partialTicks,
                                              CallbackInfoReturnable<EntityRenderState> callback) {
        final EntityRenderState state = callback.getReturnValue();
        if (state == null || entity instanceof Player) {
            return;
        }
        final ClientRegionAnimationClock clock = ClientRegionAnimationClock.at(
                entity.level(), entity.getX(), entity.getY(), entity.getZ());
        if (clock == null) {
            return;
        }
        if (clock.frozen()) {
            // The client entity tick is skipped in a frozen region. Do not use
            // the absolute region clock: that resets long-lived entities to a
            // small age and makes them snap/jitter. Keep the entity's own age
            // and drop the frame partial tick, which would otherwise cycle
            // 0..1 forever while tickCount stays constant.
            state.ageInTicks = entity.tickCount;
        } else {
            final double animationTicks = clock.animationTicks(
                    entity.level(), partialTicks);
            if (!Double.isFinite(animationTicks)) {
                return;
            }
            state.ageInTicks = (float) animationTicks;
        }

        if (state instanceof LivingEntityRenderState living) {
            final double scale = ClientRegionTickCache.INSTANCE.animationScaleAt(
                    entity.level(), entity.getX(), entity.getY(), entity.getZ());
            if (Double.isFinite(scale) && Math.abs(scale - 1.0) > 1.0e-6) {
                living.walkAnimationSpeed *= (float) Math.max(0.0, scale);
            }
        }
    }
}
