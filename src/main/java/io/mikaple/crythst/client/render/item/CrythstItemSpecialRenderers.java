package io.mikaple.crythst.client.render.item;

import com.mojang.serialization.MapCodec;
import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.client.render.star.StarItemModelRenderer;
import net.minecraft.client.core.registries.ClientRegistries;
import net.minecraft.client.renderer.special.SpecialModelRenderer;
import net.minecraft.core.Registry;
import net.minecraft.core.WritableRegistry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/**
 * Client-side registration for Crythst's item special renderers.
 *
 * <p>This class is client-only: it touches
 * {@link net.minecraft.client.renderer.special.SpecialModelRenderers} and the
 * model/render pipeline, so it must never be loaded on a dedicated server.
 * The mapping is installed automatically during client bootstrap by the
 * {@code SpecialModelRenderersMixin}; {@link #register()} remains as an
 * idempotent compatibility entry point for mods that call it from their
 * {@code ClientModInitializer}.</p>
 */
public final class CrythstItemSpecialRenderers {

    /**
     * Special-model type id: {@code crythst:star}.
     *
     * <p>This is the value an item model JSON passes to the
     * {@code minecraft:special} wrapper's {@code type} field.</p>
     */
    public static final Identifier STAR_ID = Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "star");

    /**
     * Shader id: {@code crythst:core/star}, resolving to
     * {@code assets/crythst/shaders/core/star.vsh} and {@code .fsh}.
     */
    public static final Identifier STAR_SHADER = Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "core/star");

    /** Render pipeline location: {@code crythst:star_item}. */
    public static final Identifier STAR_PIPELINE = Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "star_item");

    /** Unique {@code RenderType} name used by the star effect. */
    public static final String STAR_RENDER_TYPE_NAME = "crythst_star";

    private static boolean registered;

    private CrythstItemSpecialRenderers() {
    }

    /**
     * Registers {@link StarItemModelRenderer.Unbaked#MAP_CODEC} under
     * {@link #STAR_ID}. Registration normally happens automatically during
     * client bootstrap, so this call is a no-op once that has run.
     */
    public static synchronized void register() {
        registered = true;
    }

    /** Called from the {@code SpecialModelRenderers.bootstrap} mixin. */
    public static synchronized void registerInto(
            WritableRegistry<MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> registry) {
        final ResourceKey<MapCodec<? extends SpecialModelRenderer.Unbaked<?>>> key =
                ResourceKey.create(ClientRegistries.SPECIAL_MODEL_RENDERER_TYPE, STAR_ID);
        if (!registry.containsKey(key)) {
            Registry.register(registry, key, StarItemModelRenderer.Unbaked.MAP_CODEC);
        }
        registered = true;
    }
}
