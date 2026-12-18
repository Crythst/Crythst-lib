package io.mikaple.crythst.client.render.star;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.renderpearl.api.vertex.VertexFormat;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import io.mikaple.crythst.client.render.item.CrythstItemSpecialRenderers;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.oit.OitPipelineSet;
import net.minecraft.client.renderer.oit.OitStage;
import net.minecraft.client.renderer.rendertype.CrythstRenderTypes;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.resources.Identifier;

import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The {@link RenderType}s used by the star mask overlay.
 *
 * <p>Two overlay types exist because vanilla item rendering splits submissions
 * by {@link RenderType#hasBlending()}:</p>
 * <ul>
 *     <li>{@code crythst_star} - opaque, used for cutout quads. It joins the
 *     solid feature phase and is therefore drawn after the real solid model.</li>
 *     <li>{@code crythst_star_translucent} - blended, used for translucent
 *     quads. It joins the translucent phase and provides OIT pipeline variants
 *     so improved transparency (OIT) works too.</li>
 * </ul>
 *
 * <p>Both copy the bind groups, vertex format, primitive topology and colour
 * targets of vanilla's item pipelines, then replace the shaders with
 * {@code assets/crythst/shaders/core/star.vsh/.fsh} and force
 * {@code writeDepth = false} with a reversed-Z
 * {@link CompareOp#GREATER_THAN_OR_EQUAL} test. The second pass therefore
 * decorates only pixels where the real model is already the front-most
 * surface; it can neither z-fight with the model nor write depth that would
 * affect later geometry.</p>
 *
 * <p>Pipelines need no registration: {@code PipelineCache} compiles them on
 * demand from the shader sources of the current resource packs.</p>
 */
final class StarRenderTypes {

    private static final String STAR_RENDER_TYPE_NAME = "crythst_star";
    private static final String STAR_TRANSLUCENT_RENDER_TYPE_NAME = "crythst_star_translucent";

    private static final Identifier STAR_TRANSLUCENT_PIPELINE =
            Identifier.fromNamespaceAndPath(CrythstItemSpecialRenderers.STAR_PIPELINE.getNamespace(),
                    "star_item_translucent");

    /** One RenderType per atlas and per blend mode (items.png or blocks.png). */
    private static final Map<AtlasKey, RenderType> STAR_BY_ATLAS = new ConcurrentHashMap<>();

    private static volatile RenderPipeline opaquePipeline;
    private static volatile RenderPipeline translucentNonOitPipeline;
    private static final Map<OitStage, RenderPipeline> TRANSLUCENT_OIT_PIPELINES =
            new EnumMap<>(OitStage.class);

    private StarRenderTypes() {
    }

    /** The star overlay render type bound to the given atlas and blend mode. */
    static RenderType forAtlas(Identifier atlasLocation, boolean translucent) {
        AtlasKey key = new AtlasKey(atlasLocation, translucent);
        return STAR_BY_ATLAS.computeIfAbsent(key, ignored -> translucent
                ? createTranslucentType(atlasLocation)
                : createOpaqueType(atlasLocation));
    }

    private static RenderType createOpaqueType(Identifier atlas) {
        RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(opaquePipeline())
                .withTexture("Sampler0", atlas)
                .useLightmap()
                .useOverlay()
                .setOutline(RenderSetup.OutlineProperty.NONE);
        return CrythstRenderTypes.create(STAR_RENDER_TYPE_NAME, setup.createRenderSetup());
    }

    private static RenderType createTranslucentType(Identifier atlas) {
        final OitPipelineSet oit = new OitPipelineSet(
                translucentPipeline(OitStage.DEPTH_BOUNDS),
                translucentPipeline(OitStage.TRANSMITTANCE),
                translucentPipeline(OitStage.ACCUMULATE));
        RenderSetup.RenderSetupBuilder setup = RenderSetup.builder(translucentPipeline(null))
                .withTexture("Sampler0", atlas)
                .useLightmap()
                .useOverlay()
                .setOutline(RenderSetup.OutlineProperty.NONE)
                .setOitPipelines(oit)
                .sortOnUpload();
        return CrythstRenderTypes.create(STAR_TRANSLUCENT_RENDER_TYPE_NAME,
                setup.createRenderSetup());
    }

    private static RenderPipeline opaquePipeline() {
        RenderPipeline result = opaquePipeline;
        if (result == null) {
            synchronized (StarRenderTypes.class) {
                result = opaquePipeline;
                if (result == null) {
                    result = buildPipeline(RenderPipelines.ITEM_CUTOUT, null,
                            CrythstItemSpecialRenderers.STAR_PIPELINE);
                    opaquePipeline = result;
                }
            }
        }
        return result;
    }

    private static RenderPipeline translucentPipeline(OitStage stage) {
        if (stage == null) {
            RenderPipeline result = translucentNonOitPipeline;
            if (result == null) {
                synchronized (StarRenderTypes.class) {
                    result = translucentNonOitPipeline;
                    if (result == null) {
                        result = buildPipeline(RenderPipelines.ITEM_TRANSLUCENT, null,
                                STAR_TRANSLUCENT_PIPELINE);
                        translucentNonOitPipeline = result;
                    }
                }
            }
            return result;
        }
        synchronized (TRANSLUCENT_OIT_PIPELINES) {
            return TRANSLUCENT_OIT_PIPELINES.computeIfAbsent(stage,
                    key -> buildPipeline(RenderPipelines.OIT_ITEM.getPipeline(key), key,
                            STAR_TRANSLUCENT_PIPELINE));
        }
    }

    private static RenderPipeline buildPipeline(RenderPipeline base,
                                                OitStage stage,
                                                Identifier location) {
        final RenderPipeline.Builder builder = RenderPipeline.builder()
                // Points at our shaders: assets/crythst/shaders/core/star.{vsh,fsh}
                .withVertexShader(CrythstItemSpecialRenderers.STAR_SHADER)
                .withFragmentShader(CrythstItemSpecialRenderers.STAR_SHADER)
                .withLocation(location)
                // The overlay only draws effect-mask texels; everything else is
                // discarded instead of sampling the real texture.
                .withShaderDefine("STAR_MASK_ONLY");

        if (stage != null) {
            builder.withShaderDefine("OIT")
                    .withShaderDefine("OIT_NUMBER_OF_DEPTH_BINS", 8)
                    .withShaderDefine("OIT_TRANSMITTANCE_TARGET_COUNT", 2);
            switch (stage) {
                case DEPTH_BOUNDS -> builder
                        .withShaderDefine("OIT_ALPHA_ONLY")
                        .withShaderDefine("OIT_DEPTH_BOUNDS");
                case TRANSMITTANCE -> builder
                        .withShaderDefine("OIT_ALPHA_ONLY")
                        .withShaderDefine("OIT_TRANSMITTANCE");
                case ACCUMULATE -> builder
                        .withShaderDefine("OIT_ACCUMULATE");
            }
        }

        // Preserve the vanilla item pipeline layout (uniforms, vertex format,
        // colour target format/blending). Only depth behaviour and shaders
        // differ.
        for (BindGroupLayout layout : base.getBindGroupLayouts()) {
            builder.withBindGroupLayout(layout);
        }
        final java.util.List<VertexFormat> vertexFormats = base.getVertexFormatBindings();
        for (int i = 0; i < vertexFormats.size(); i++) {
            builder.withVertexBinding(i, vertexFormats.get(i));
        }
        final java.util.List<ColorTargetState> colorTargets = base.getColorTargetStates();
        for (int i = 0; i < colorTargets.size(); i++) {
            builder.withColorTargetState(i, colorTargets.get(i));
        }

        return builder
                .withPrimitiveTopology(base.getPrimitiveTopology())
                // The real pass owns depth. The overlay tests against it, but
                // must never write depth: later geometry (including translucent
                // quads and other items) must not be occluded by the star pass.
                .withDepthStencilState(new DepthStencilState(
                        depthCompare(StarRenderPlan.STAR_DEPTH_TEST),
                        StarRenderPlan.STAR_WRITES_DEPTH))
                .withPolygonMode(base.getPolygonMode())
                .withCull(base.isCull())
                .withPushConstantSize(base.pushConstantSize())
                .build();
    }

    private static CompareOp depthCompare(StarRenderPlan.DepthTest depthTest) {
        return switch (depthTest) {
            case GREATER_THAN_OR_EQUAL -> CompareOp.GREATER_THAN_OR_EQUAL;
        };
    }

    private record AtlasKey(Identifier atlas, boolean translucent) {
    }
}
