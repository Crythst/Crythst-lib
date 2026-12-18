package io.mikaple.crythst.api.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.resources.Identifier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrythstRenderApiTest {
    @AfterEach
    void cleanUp() {
        CrythstRenderEvents.clear();
        RenderPipelines.clear();
    }

    @Test
    void stageListenersRunInOrderAndSurviveFailures() throws Exception {
        final List<String> calls = new ArrayList<>();
        final AutoCloseable first = CrythstRenderEvents.registerRenderStage(
                RenderStage.AFTER_OPAQUE_TERRAIN,
                context -> calls.add("first:" + context.stage()));
        CrythstRenderEvents.registerRenderStage(RenderStage.AFTER_OPAQUE_TERRAIN,
                context -> {
                    throw new IllegalStateException("intentional test failure");
                });
        CrythstRenderEvents.registerRenderStage(RenderStage.AFTER_OPAQUE_TERRAIN,
                context -> calls.add("last:" + context.partialTick()));
        assertEquals(3, CrythstRenderEvents.renderStageListenerCount(
                RenderStage.AFTER_OPAQUE_TERRAIN));
        assertTrue(CrythstRenderEvents.hasRenderStageListeners(
                RenderStage.AFTER_OPAQUE_TERRAIN));
        assertFalse(CrythstRenderEvents.hasRenderStageListeners(RenderStage.BEFORE_GIZMOS));

        final RenderContext context = new RenderContext(
                RenderStage.AFTER_OPAQUE_TERRAIN, null, null, null, null, null,
                0.5F, 42L, false, null, null, null);
        CrythstRenderEvents.fireRenderStage(context);

        assertEquals(List.of("first:AFTER_OPAQUE_TERRAIN", "last:0.5"), calls);
        first.close();
        assertEquals(2, CrythstRenderEvents.renderStageListenerCount(
                RenderStage.AFTER_OPAQUE_TERRAIN));
        assertThrows(NullPointerException.class, () -> new RenderContext(
                null, null, null, null, null, null, 0.0F, 0L, false, null, null, null));
    }

    @Test
    void framePassRegistryAndReloadHooksTrackRegistrations() throws Exception {
        assertFalse(CrythstRenderEvents.hasFramePassHooks());
        final FramePassHook hook = context -> context.mainTarget();
        CrythstRenderEvents.registerFramePass(hook);
        assertEquals(1, CrythstRenderEvents.framePassHookCount());
        CrythstRenderEvents.unregisterFramePass(hook);
        assertEquals(0, CrythstRenderEvents.framePassHookCount());

        final RenderPipeline pipeline = RenderPipeline.builder()
                .withLocation(Identifier.fromNamespaceAndPath("test", "pipeline"))
                .withVertexShader(Identifier.fromNamespaceAndPath("minecraft", "core/position_tex"))
                .withFragmentShader(Identifier.fromNamespaceAndPath("minecraft", "core/position_tex"))
                .withVertexBinding(0, DefaultVertexFormat.POSITION_TEX)
                .withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
                .withColorTargetState(new ColorTargetState(java.util.Optional.empty(), GpuFormat.RGBA8_UNORM, 15))
                .withDepthStencilState(new DepthStencilState(
                        CompareOp.GREATER_THAN_OR_EQUAL, false))
                .withCull(false)
                .build();
        final Identifier id = Identifier.fromNamespaceAndPath("test", "pipeline");
        final AutoCloseable registration = RenderPipelines.register(id, pipeline);
        assertEquals(pipeline, RenderPipelines.get(id));
        assertNotNull(RenderPipelines.get(id));
        assertEquals(1, RenderPipelines.registeredPipelineCount());

        final AtomicInteger reloads = new AtomicInteger();
        final AutoCloseable reload = RenderPipelines.onResourceReload(reloads::incrementAndGet);
        RenderPipelines.fireResourceReload();
        RenderPipelines.fireResourceReload();
        assertEquals(2, reloads.get());
        reload.close();
        RenderPipelines.fireResourceReload();
        assertEquals(2, reloads.get());

        registration.close();
        assertNull(RenderPipelines.get(id));
        assertEquals(0, RenderPipelines.registeredPipelineCount());
    }
}
