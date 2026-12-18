package io.mikaple.crythst.api.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Read-only context passed to {@link RenderStageListener}s.
 *
 * <p>This is a client-render-thread object. The renderer / pass references are
 * only valid for the duration of the callback and must not be retained.</p>
 *
 * @param stage               lifecycle stage being dispatched
 * @param gameRenderer        active game renderer
 * @param levelRenderer       active level renderer
 * @param levelState          extracted level render state for this frame
 * @param level               current client level, if any
 * @param camera              active camera, if any
 * @param partialTick         frame partial tick
 * @param gameTime            client game time
 * @param portalDestination   true for Crythst's nested portal destination pass
 * @param renderPass          active RenderPearl pass for pass stages, else null
 * @param submitNodeCollector collector for submit stages, else null
 * @param poseStack           pose stack for submit stages, else null
 */
public record RenderContext(
        RenderStage stage,
        @Nullable GameRenderer gameRenderer,
        @Nullable LevelRenderer levelRenderer,
        @Nullable LevelRenderState levelState,
        @Nullable ClientLevel level,
        @Nullable Camera camera,
        float partialTick,
        long gameTime,
        boolean portalDestination,
        @Nullable RenderPass renderPass,
        @Nullable SubmitNodeCollector submitNodeCollector,
        @Nullable PoseStack poseStack
) {
    public RenderContext {
        Objects.requireNonNull(stage, "stage");
    }

    /** True when this stage belongs to the nested portal destination view. */
    public boolean isPortalDestination() {
        return portalDestination;
    }
}
