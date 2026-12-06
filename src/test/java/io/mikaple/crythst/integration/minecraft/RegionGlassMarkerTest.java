package io.mikaple.crythst.integration.minecraft;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.DyeColor;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

class RegionGlassMarkerTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void colorIsStableAndUsesTheDyePalette() {
        final UUID id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        final DyeColor color = RegionGlassMarker.color(id);
        assertNotNull(color);
        assertEquals(color, RegionGlassMarker.color(id));
        assertEquals(16, DyeColor.VALUES.size());
    }

    @Test
    void markerNameIsReserved() {
        assertEquals("crythst:region_glass", RegionGlassMarker.CUSTOM_NAME);
    }
}
