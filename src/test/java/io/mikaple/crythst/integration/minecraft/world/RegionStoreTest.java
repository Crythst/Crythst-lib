package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionAttributes;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionStoreTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void nbtCodecRoundTripsRegionsAndAttributes() {
        final RegionAttributes attributes = new RegionAttributes(Map.of(
                "owner", "mikaple", "priority", "7"));
        final RegionTickSettings ticks = new RegionTickSettings(
                40, true, true, false, false, false, 4);
        final WorldRegion region = new WorldRegion(
                "spawn", Level.OVERWORLD,
                new RegionBounds(-16, -16, 31, 31, -64, 320),
                true, attributes, ticks);

        final RegionStore store = new RegionStore();
        store.create(region);
        assertThrows(IllegalArgumentException.class, () -> store.create(region));

        final CompoundTag encoded = (CompoundTag) RegionStore.TYPE.codec()
                .encodeStart(NbtOps.INSTANCE, store)
                .getOrThrow();
        final RegionStore decoded = RegionStore.TYPE.codec()
                .parse(NbtOps.INSTANCE, encoded)
                .getOrThrow();

        assertEquals(1, decoded.size());
        assertEquals(region, decoded.get("spawn").orElseThrow());
        assertEquals("mikaple", decoded.get("spawn").orElseThrow()
                .attributes().getString("owner", ""));
        assertEquals(4, decoded.get("spawn").orElseThrow()
                .tickSettings().maxChunksPerTick());
    }

    @Test
    void putReplaceEnableAndRemoveMaintainStableNames() {
        final RegionStore store = new RegionStore();
        WorldRegion a = WorldRegion.create("beta", Level.OVERWORLD,
                new RegionBounds(0, 0, 1, 1, 0, 1));
        final WorldRegion c = WorldRegion.create("alpha", Level.OVERWORLD,
                new RegionBounds(2, 2, 3, 3, 0, 1));
        store.create(a);
        store.create(c);

        assertEquals(java.util.List.of("alpha", "beta"), store.names());
        a = a.withEnabled(false);
        assertTrue(store.replace(a));
        assertFalse(store.get("beta").orElseThrow().enabled());
        assertTrue(store.setEnabled("beta", true).orElseThrow().enabled());
        assertTrue(store.setBounds("beta",
                new RegionBounds(5, 5, 6, 6, 2, 3)).isPresent());
        assertEquals(5, store.get("beta").orElseThrow().bounds().west());
        assertTrue(store.remove("beta"));
        assertFalse(store.remove("beta"));
        assertEquals(1, store.size());
    }
}
