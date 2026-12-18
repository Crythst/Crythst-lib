package io.mikaple.crythst.api.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;

/**
 * Registers a custom framegraph pass for a level frame.
 *
 * <p>The hook runs on the render thread while the framegraph is being built.
 * It must not execute GPU commands directly; all work belongs inside the
 * framegraph pass.</p>
 */
@FunctionalInterface
public interface FramePassHook {
    /** Adds passes and returns the updated main target handle. */
    ResourceHandle<RenderTarget> register(FramePassContext context);
}
