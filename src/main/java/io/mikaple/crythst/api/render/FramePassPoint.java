package io.mikaple.crythst.api.render;

/** Insertion points for custom framegraph passes in a level frame. */
public enum FramePassPoint {
    /** After the vanilla main pass and before Crythst's portal pass. */
    AFTER_MAIN_PASS,
    /** After Crythst's portal pass, suitable for post-processing effects. */
    AFTER_PORTALS
}
