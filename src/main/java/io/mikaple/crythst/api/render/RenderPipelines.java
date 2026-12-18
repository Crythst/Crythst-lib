package io.mikaple.crythst.api.render;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import io.mikaple.crythst.Crythst;
import net.minecraft.resources.Identifier;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Public registry for custom {@link RenderPipeline}s and reload hooks.
 *
 * <p>Future shader-pack support can use this registry to share pipelines with
 * dependent mods and rebuild them after resource-pack changes. Crythst's own
 * pipeline ids are exposed as constants so compatibility layers can identify
 * them without hard-coded strings.</p>
 */
public final class RenderPipelines {
    /** Built-in pipeline ids used by Crythst rendering. */
    public static final Identifier PORTAL_SURFACE =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_surface");
    public static final Identifier PORTAL_VIEW_SURFACE =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_view_surface");
    public static final Identifier PORTAL_DEBUG_BLIT =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_debug_blit");
    public static final Identifier PORTAL_MASK =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_mask");
    public static final Identifier PORTAL_MASK_DEPTH =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_mask_depth");
    public static final Identifier PORTAL_DEPTH_CLEAR =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_depth_clear");
    public static final Identifier PORTAL_COMPOSITE =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "portal_composite");

    private static final Map<Identifier, RenderPipeline> PIPELINES = new ConcurrentHashMap<>();
    private static final CopyOnWriteArrayList<Runnable> RELOAD_LISTENERS =
            new CopyOnWriteArrayList<>();

    private RenderPipelines() {
    }

    /**
     * Registers (or replaces) a custom pipeline under {@code id}.
     *
     * @return a handle that unregisters this exact registration when closed
     */
    public static AutoCloseable register(Identifier id, RenderPipeline pipeline) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(pipeline, "pipeline");
        PIPELINES.put(id, pipeline);
        return () -> PIPELINES.remove(id, pipeline);
    }

    /** Returns a registered pipeline, or {@code null}. */
    public static @Nullable RenderPipeline get(Identifier id) {
        return id == null ? null : PIPELINES.get(id);
    }

    /** Immutable snapshot of all registered custom pipelines. */
    public static Map<Identifier, RenderPipeline> all() {
        return Collections.unmodifiableMap(Map.copyOf(PIPELINES));
    }

    /** Unregisters a pipeline id. */
    public static void unregister(Identifier id) {
        if (id != null) {
            PIPELINES.remove(id);
        }
    }

    /** Number of registered custom pipelines. */
    public static int registeredPipelineCount() {
        return PIPELINES.size();
    }

    /**
     * Registers a callback fired after client resource reload.
     *
     * @return a handle that removes the callback when closed
     */
    public static AutoCloseable onResourceReload(Runnable listener) {
        Objects.requireNonNull(listener, "listener");
        RELOAD_LISTENERS.add(listener);
        return () -> RELOAD_LISTENERS.remove(listener);
    }

    /** Removes all registered custom pipelines and reload listeners. */
    public static void clear() {
        PIPELINES.clear();
        RELOAD_LISTENERS.clear();
    }

    /** Diagnostic number of reload listeners. */
    public static int reloadListenerCount() {
        return RELOAD_LISTENERS.size();
    }

    /** Internal dispatch point called by the client reload listener. */
    public static void fireResourceReload() {
        for (Runnable listener : RELOAD_LISTENERS) {
            try {
                listener.run();
            } catch (Throwable error) {
                Crythst.LOGGER.error("Render pipeline reload listener failed", error);
            }
        }
    }
}
