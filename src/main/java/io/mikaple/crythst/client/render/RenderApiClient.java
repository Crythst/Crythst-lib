package io.mikaple.crythst.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.render.CrythstRenderEvents;
import io.mikaple.crythst.api.render.RenderContext;
import io.mikaple.crythst.api.render.RenderPipelines;
import io.mikaple.crythst.api.render.RenderStage;
import net.fabricmc.fabric.api.client.rendering.v1.level.AbstractLevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelExtractionEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderPassRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelSubmitContext;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Fabric bridge that dispatches Crythst's public render API events.
 *
 * <p>Kept separate from the API package so shader integrations only compile
 * against {@code io.mikaple.crythst.api.render} and never need Fabric event
 * classes.</p>
 */
public final class RenderApiClient {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final ThreadLocal<Integer> NESTED_DEPTH =
            ThreadLocal.withInitial(() -> 0);

    private RenderApiClient() {
    }

    /** Marks nested rendering such as a portal destination pass. */
    public static void beginNestedRender() {
        NESTED_DEPTH.set(NESTED_DEPTH.get() + 1);
    }

    /** Restores the nested render depth. */
    public static void endNestedRender() {
        final int next = NESTED_DEPTH.get() - 1;
        if (next <= 0) {
            NESTED_DEPTH.remove();
        } else {
            NESTED_DEPTH.set(next);
        }
    }

    /** Whether the current level render is a nested destination pass. */
    public static boolean isNestedRender() {
        return NESTED_DEPTH.get() > 0;
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        LevelRenderEvents.BEFORE_BLOCK_OUTLINE.register((context, outline) -> {
            dispatch(RenderStage.BEFORE_BLOCK_OUTLINE, context, null, null, null);
            return true;
        });
        LevelRenderEvents.BEFORE_GIZMOS.register(context ->
                dispatch(RenderStage.BEFORE_GIZMOS, context, null, null, null));
        LevelRenderEvents.COLLECT_SUBMITS.register(context ->
                dispatch(RenderStage.COLLECT_SUBMITS, context, null,
                        context.submitNodeCollector(), context.poseStack()));
        LevelRenderEvents.BEFORE_RENDER_PASS.register(context ->
                dispatch(RenderStage.BEFORE_RENDER_PASS, context, null, null, null));
        LevelRenderEvents.START_MAIN.register(context ->
                dispatch(RenderStage.BEFORE_MAIN_RENDER, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.AFTER_OPAQUE_TERRAIN.register(context ->
                dispatch(RenderStage.AFTER_OPAQUE_TERRAIN, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.AFTER_SOLID_FEATURES.register(context ->
                dispatch(RenderStage.AFTER_SOLID_FEATURES, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.BEFORE_TRANSLUCENT_TERRAIN.register(context ->
                dispatch(RenderStage.BEFORE_TRANSLUCENT_TERRAIN, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.AFTER_TRANSLUCENT_TERRAIN.register(context ->
                dispatch(RenderStage.AFTER_TRANSLUCENT_TERRAIN, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(context ->
                dispatch(RenderStage.AFTER_TRANSLUCENT_FEATURES, context,
                        context.renderPass(), null, null));
        LevelRenderEvents.AFTER_RENDER_PASS.register(context ->
                dispatch(RenderStage.AFTER_RENDER_PASS, context, null, null, null));
        LevelRenderEvents.END_MAIN.register(context ->
                dispatch(RenderStage.AFTER_MAIN_RENDER, context,
                        context.renderPass(), null, null));
        LevelExtractionEvents.END_EXTRACTION.register(RenderApiClient::dispatchEndExtraction);
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(
                Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "render_api"),
                (ResourceManagerReloadListener) resources -> RenderPipelines.fireResourceReload());
        Crythst.LOGGER.info("Crythst render API hooks registered");
    }

    /** Called at the head of {@code LevelExtractor.extract}. */
    public static void fireBeforeExtraction(DeltaTracker deltaTracker, Camera camera,
                                            float partialTick) {
        if (!CrythstRenderEvents.hasRenderStageListeners(RenderStage.BEFORE_LEVEL_EXTRACT)) {
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        if (client == null) {
            return;
        }
        final GameRenderer gameRenderer = client.gameRenderer;
        final LevelRenderer levelRenderer = client.levelRenderer;
        final LevelRenderState levelState = gameRenderer == null
                || gameRenderer.gameRenderState() == null
                ? null : gameRenderer.gameRenderState().levelRenderState;
        final ClientLevel level = client.level;
        final float tick = deltaTracker == null ? partialTick
                : deltaTracker.getGameTimeDeltaPartialTick(false);
        CrythstRenderEvents.fireRenderStage(new RenderContext(
                RenderStage.BEFORE_LEVEL_EXTRACT, gameRenderer, levelRenderer, levelState,
                level, camera, tick, level == null ? 0L : level.getGameTime(),
                isNestedRender(), null, null, null));
    }

    private static void dispatchEndExtraction(LevelExtractionContext context) {
        if (!CrythstRenderEvents.hasRenderStageListeners(RenderStage.AFTER_LEVEL_EXTRACT)) {
            return;
        }
        final float partialTick = context.deltaTracker() == null ? 0.0F
                : context.deltaTracker().getGameTimeDeltaPartialTick(false);
        final ClientLevel level = context.level();
        CrythstRenderEvents.fireRenderStage(new RenderContext(
                RenderStage.AFTER_LEVEL_EXTRACT, context.gameRenderer(),
                context.levelRenderer(), context.levelState(), level, context.camera(),
                partialTick, level == null ? 0L : level.getGameTime(),
                isNestedRender(), null, null, null));
    }

    private static void dispatch(RenderStage stage, AbstractLevelRenderContext context,
                                 RenderPass renderPass, SubmitNodeCollector collector,
                                 PoseStack poseStack) {
        if (!CrythstRenderEvents.hasRenderStageListeners(stage) || context == null) {
            return;
        }
        final Minecraft client = Minecraft.getInstance();
        final ClientLevel level = client == null ? null : client.level;
        final Camera camera = client == null || client.gameRenderer == null
                ? null : client.gameRenderer.mainCamera();
        final float partialTick = client == null || client.getDeltaTracker() == null
                ? 0.0F : client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        CrythstRenderEvents.fireRenderStage(new RenderContext(
                stage, context.gameRenderer(), context.levelRenderer(), context.levelState(),
                level, camera, partialTick, level == null ? 0L : level.getGameTime(),
                isNestedRender(), renderPass, collector, poseStack));
    }
}
