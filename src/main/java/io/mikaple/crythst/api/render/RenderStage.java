package io.mikaple.crythst.api.render;

/**
 * Public client render lifecycle stages exposed by Crythst.
 *
 * <p>The stages mirror the 26.4.1 extraction / framegraph / level-render
 * pipeline and give shader and post-processing integrations stable places to
 * inspect render state or wrap submissions without mixins into Crythst's own
 * renderers.</p>
 */
public enum RenderStage {
    /** Before the main level extraction begins. */
    BEFORE_LEVEL_EXTRACT,
    /** After the main level extraction finishes (before portal extraction). */
    AFTER_LEVEL_EXTRACT,
    /** Before the main colour+depth render pass. */
    BEFORE_MAIN_RENDER,
    /** After opaque terrain has been drawn. */
    AFTER_OPAQUE_TERRAIN,
    /** After solid feature submissions have been drawn. */
    AFTER_SOLID_FEATURES,
    /** Before translucent terrain has been drawn. */
    BEFORE_TRANSLUCENT_TERRAIN,
    /** After translucent terrain has been drawn. */
    AFTER_TRANSLUCENT_TERRAIN,
    /** After translucent feature submissions have been drawn. */
    AFTER_TRANSLUCENT_FEATURES,
    /** Before the block outline is submitted. */
    BEFORE_BLOCK_OUTLINE,
    /** Before debug gizmos are emitted. */
    BEFORE_GIZMOS,
    /** While feature submissions are collected for the current frame. */
    COLLECT_SUBMITS,
    /** Before a terrain render pass executes. */
    BEFORE_RENDER_PASS,
    /** After a terrain render pass executes. */
    AFTER_RENDER_PASS,
    /** After the main render pass finishes. */
    AFTER_MAIN_RENDER
}
