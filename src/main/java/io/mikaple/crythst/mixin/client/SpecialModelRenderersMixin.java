package io.mikaple.crythst.mixin.client;

import com.mojang.serialization.MapCodec;
import io.mikaple.crythst.client.render.item.CrythstItemSpecialRenderers;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
import net.minecraft.core.WritableRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Registers the Crythst star special-model renderer into vanilla's
 * client-side special-model registry during bootstrap.
 */
@Mixin(SpecialModelRenderers.class)
public abstract class SpecialModelRenderersMixin {
    @Inject(method = "bootstrap", at = @At("TAIL"))
    private static void crythst$registerStarRenderer(
            WritableRegistry<MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> registry,
            CallbackInfo ci) {
        CrythstItemSpecialRenderers.registerInto(registry);
    }
}
