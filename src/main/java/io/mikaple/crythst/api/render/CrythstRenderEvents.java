package io.mikaple.crythst.api.render;

import com.mojang.blaze3d.framegraph.FrameGraphBuilder;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.resource.ResourceHandle;
import io.mikaple.crythst.Crythst;
import net.minecraft.client.Minecraft;

import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Thread-safe public render event bus for shader, lighting and post-processing
 * integrations.
 *
 * <p>Callbacks run on the client render thread. Registration and removal are
 * safe from any thread. A failing listener is logged and does not prevent
 * later listeners from running.</p>
 */
public final class CrythstRenderEvents {
    private static final Map<RenderStage, CopyOnWriteArrayList<RenderStageListener>> STAGE_LISTENERS =
            new EnumMap<>(RenderStage.class);
    private static final CopyOnWriteArrayList<FramePassHook> FRAME_PASS_HOOKS =
            new CopyOnWriteArrayList<>();

    static {
        for (RenderStage stage : RenderStage.values()) {
            STAGE_LISTENERS.put(stage, new CopyOnWriteArrayList<>());
        }
    }

    private CrythstRenderEvents() {
    }

    /**
     * Registers a listener for one render stage.
     *
     * @return a handle that removes the listener when closed
     */
    public static AutoCloseable registerRenderStage(RenderStage stage,
                                                    RenderStageListener listener) {
        Objects.requireNonNull(stage, "stage");
        Objects.requireNonNull(listener, "listener");
        final List<RenderStageListener> listeners = STAGE_LISTENERS.get(stage);
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    /** Removes a previously registered stage listener. */
    public static void unregisterRenderStage(RenderStage stage,
                                             RenderStageListener listener) {
        if (stage == null || listener == null) {
            return;
        }
        STAGE_LISTENERS.get(stage).remove(listener);
    }

    /**
     * Registers a custom framegraph pass hook.
     *
     * @return a handle that removes the hook when closed
     */
    public static AutoCloseable registerFramePass(FramePassHook hook) {
        Objects.requireNonNull(hook, "hook");
        FRAME_PASS_HOOKS.add(hook);
        return () -> FRAME_PASS_HOOKS.remove(hook);
    }

    /** Removes a previously registered frame pass hook. */
    public static void unregisterFramePass(FramePassHook hook) {
        if (hook != null) {
            FRAME_PASS_HOOKS.remove(hook);
        }
    }

    /** Whether any listener is registered for a stage (cheap render-thread check). */
    public static boolean hasRenderStageListeners(RenderStage stage) {
        return stage != null && !STAGE_LISTENERS.get(stage).isEmpty();
    }

    /** Whether any custom framegraph pass hook is registered. */
    public static boolean hasFramePassHooks() {
        return !FRAME_PASS_HOOKS.isEmpty();
    }

    /** Diagnostic listener count for a stage. */
    public static int renderStageListenerCount(RenderStage stage) {
        return stage == null ? 0 : STAGE_LISTENERS.get(stage).size();
    }

    /** Diagnostic number of registered framegraph pass hooks. */
    public static int framePassHookCount() {
        return FRAME_PASS_HOOKS.size();
    }

    /** Removes all listeners and framegraph hooks. Intended for tests/reload. */
    public static void clear() {
        for (List<RenderStageListener> listeners : STAGE_LISTENERS.values()) {
            listeners.clear();
        }
        FRAME_PASS_HOOKS.clear();
    }

    /** Internal dispatch point used by the client render bridge. */
    public static void fireRenderStage(RenderContext context) {
        Objects.requireNonNull(context, "context");
        final List<RenderStageListener> listeners = STAGE_LISTENERS.get(context.stage());
        if (listeners.isEmpty()) {
            return;
        }
        for (RenderStageListener listener : listeners) {
            try {
                listener.onRenderStage(context);
            } catch (Throwable error) {
                Crythst.LOGGER.error("Render stage listener failed at {}", context.stage(), error);
            }
        }
    }

    /**
     * Internal dispatch point used while building the level framegraph.
     * Hooks run in registration order and may replace the main target handle.
     */
    public static ResourceHandle<RenderTarget> fireFramePasses(FramePassPoint point,
                                                               FrameGraphBuilder frame,
                                                               ResourceHandle<RenderTarget> main) {
        if (FRAME_PASS_HOOKS.isEmpty() || point == null || frame == null || main == null) {
            return main;
        }
        final Minecraft client = Minecraft.getInstance();
        int width = 0;
        int height = 0;
        float partialTick = 0.0F;
        if (client != null) {
            if (client.gameRenderer != null && client.gameRenderer.mainRenderTarget() != null) {
                width = client.gameRenderer.mainRenderTarget().width;
                height = client.gameRenderer.mainRenderTarget().height;
            }
            if (client.getDeltaTracker() != null) {
                partialTick = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
            }
        }
        ResourceHandle<RenderTarget> current = main;
        for (FramePassHook hook : FRAME_PASS_HOOKS) {
            final FramePassContext context = new FramePassContext(
                    point, frame, current, client, width, height, partialTick);
            try {
                final ResourceHandle<RenderTarget> next = hook.register(context);
                if (next != null) {
                    current = next;
                }
            } catch (Throwable error) {
                Crythst.LOGGER.error("Render frame pass hook failed at {}", point, error);
            }
        }
        return current;
    }

    /** Immutable snapshot of listeners for diagnostics/tests. */
    public static Map<RenderStage, List<RenderStageListener>> listeners() {
        final EnumMap<RenderStage, List<RenderStageListener>> copy =
                new EnumMap<>(RenderStage.class);
        for (Map.Entry<RenderStage, CopyOnWriteArrayList<RenderStageListener>> entry
                : STAGE_LISTENERS.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return Collections.unmodifiableMap(copy);
    }
}
