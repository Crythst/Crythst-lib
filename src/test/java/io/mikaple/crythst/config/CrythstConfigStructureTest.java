package io.mikaple.crythst.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class CrythstConfigStructureTest {
    @Test
    void defaultRenderOffsetLowersByASubPixelAmount() {
        final CrythstConfig config = new CrythstConfig();
        config.sanitised();
        assertEquals(-0.0001, config.structureRenderYOffset, 1.0e-12);
    }

    @Test
    void legacyPositiveRenderOffsetMigratesToTheCorrectedDefault() {
        final CrythstConfig config = new CrythstConfig();
        config.structureRenderYOffset = 0.001;
        config.sanitised();
        assertEquals(-0.0001, config.structureRenderYOffset, 1.0e-12);
    }

    @Test
    void signedRenderOffsetIsClampedAndKeepsDeliberateValues() {
        final CrythstConfig config = new CrythstConfig();
        config.structureRenderYOffset = -0.2;
        config.sanitised();
        assertEquals(-0.05, config.structureRenderYOffset, 1.0e-12);

        config.structureRenderYOffset = 0.0002;
        config.sanitised();
        assertEquals(0.0002, config.structureRenderYOffset, 1.0e-12);
    }
}
