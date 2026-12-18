package io.mikaple.crythst.mixin.client;

import io.mikaple.crythst.client.render.RenderApiClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.renderer.extract.LevelExtractor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Dispatches the public BEFORE_LEVEL_EXTRACT render stage. */
@Mixin(LevelExtractor.class)
public abstract class RenderStageLevelExtractorMixin {
    @Inject(method = "extract", at = @At("HEAD"))
    private void crythst$beforeExtract(DeltaTracker deltaTracker, Camera camera,
                                       float partialTick, CallbackInfo callback) {
        RenderApiClient.fireBeforeExtraction(deltaTracker, camera, partialTick);
    }
}
