package io.mikaple.crythst.api.world;

import net.minecraft.world.level.block.Block;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEditOptionsTest {
    @Test
    void defaultSuppressesNeighborsButKeepsClientsInSync() {
        final WorldEditOptions options = WorldEditOptions.defaults();

        assertFalse(options.applyNeighborUpdates());
        assertTrue(options.sendClientUpdates());
        assertFalse(options.spawnParticles());
        assertFalse(options.playSound());
        assertFalse(options.dropItems());
        assertTrue(options.updateBlockEntities());
        assertFalse(options.keepExisting());
        assertTrue(options.replaceAir());
        assertEquals(Block.UPDATE_NONE | Block.UPDATE_KNOWN_SHAPE
                | Block.UPDATE_CLIENTS, options.blockUpdateFlags());
    }

    @Test
    void silentSuppressesEveryFeedbackChannel() {
        final WorldEditOptions options = WorldEditOptions.silent();

        assertFalse(options.applyNeighborUpdates());
        assertFalse(options.sendClientUpdates());
        assertFalse(options.spawnParticles());
        assertFalse(options.playSound());
        assertFalse(options.dropItems());
        assertTrue(options.updateBlockEntities(), "block entities are still preserved");
        assertEquals(Block.UPDATE_NONE | Block.UPDATE_KNOWN_SHAPE,
                options.blockUpdateFlags());
    }

    @Test
    void noUpdatesKeepsTheClientFlagAndAllUpdatesEnablesNeighbors() {
        assertEquals(WorldEditOptions.defaults(), WorldEditOptions.noUpdates());
        assertEquals(Block.UPDATE_ALL, WorldEditOptions.allUpdates().blockUpdateFlags());
        assertTrue(WorldEditOptions.allUpdates().applyNeighborUpdates());
        assertEquals(Block.UPDATE_NEIGHBORS,
                WorldEditOptions.defaults().withApplyNeighborUpdates(true)
                        .withSendClientUpdates(false).blockUpdateFlags());
    }

    @Test
    void limitsAreValidatedAndCopied() {
        assertThrows(IllegalArgumentException.class,
                () -> WorldEditOptions.defaults().withMaxBlocks(0));
        assertThrows(IllegalArgumentException.class,
                () -> WorldEditOptions.defaults().withChunkBatch(0));
        final WorldEditOptions changed = WorldEditOptions.defaults()
                .withMaxBlocks(3).withChunkBatch(2);
        assertEquals(3, changed.maxBlocks());
        assertEquals(2, changed.chunkBatch());
        assertEquals(WorldEditOptions.DEFAULT_MAX_BLOCKS,
                WorldEditOptions.defaults().maxBlocks());
    }

    @Test
    void fillModesDescribeShellAndInteriorBehaviour() {
        assertTrue(FillMode.REPLACE.appliesTo(true));
        assertTrue(FillMode.REPLACE.appliesTo(false));
        assertTrue(FillMode.HOLLOW.clearsInterior());
        assertTrue(FillMode.HOLLOW.appliesTo(false));
        assertFalse(FillMode.OUTLINE.appliesTo(false));
        assertTrue(FillMode.KEEP.onlyAirTargets());
        assertFalse(FillMode.REPLACE.onlyAirTargets());
    }
}
