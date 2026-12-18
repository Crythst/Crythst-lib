package io.mikaple.crythst.mixin.client;

import io.mikaple.crythst.client.render.item.CrythstItemSpecialRenderers;
import net.minecraft.client.renderer.special.SpecialModelRenderers;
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
    private static void crythst$registerStarRenderer(CallbackInfo ci) {
        CrythstItemSpecialRenderers.registerInto();
    }
}
