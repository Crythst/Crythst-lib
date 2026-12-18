package io.mikaple.crythst.api.render;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import net.minecraft.client.Minecraft;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Context for adding custom framegraph passes to the level frame.
 *
 * <p>A hook should add its pass through {@link #frameGraph()}, read/write the
 * current {@link #mainTarget()} handle through the returned
 * {@link com.mojang.blaze3d.framegraph.FramePass}, and return the new handle
 * from {@link FramePassHook#register(FramePassContext)}. Returning the same
 * handle is valid for read-only passes.</p>
 *
 * @param point      insertion point in the level framegraph
 * @param frameGraph framegraph builder for the current frame
 * @param mainTarget current main colour+depth render target handle
 * @param client     client instance
 * @param width      current framebuffer width
 * @param height     current framebuffer height
 * @param partialTick current frame partial tick
 */
public record FramePassContext(
        FramePassPoint point,
        FrameGraphBuilder frameGraph,
        ResourceHandle<RenderTarget> mainTarget,
        @Nullable Minecraft client,
        int width,
        int height,
        float partialTick
) {
    public FramePassContext {
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(frameGraph, "frameGraph");
        Objects.requireNonNull(mainTarget, "mainTarget");
    }
}
