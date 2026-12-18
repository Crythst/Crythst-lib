package io.mikaple.crythst.api.render;

/** Callback invoked on the client render thread at a {@link RenderStage}. */
@FunctionalInterface
public interface RenderStageListener {
    void onRenderStage(RenderContext context);
}
