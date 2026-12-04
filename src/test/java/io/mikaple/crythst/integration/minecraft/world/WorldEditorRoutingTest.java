package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.BlockChange;
import io.mikaple.crythst.api.world.WorldEditBackend;
import io.mikaple.crythst.api.world.WorldEditBackendProvider;
import io.mikaple.crythst.api.world.WorldEditBackends;
import io.mikaple.crythst.api.world.WorldEditOptions;
import io.mikaple.crythst.api.world.WorldEditResult;
import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldEditorRoutingTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @BeforeEach
    @AfterEach
    void resetBackends() {
        WorldEditBackends.resetForTests();
    }

    @Test
    void editorBatchIsRoutedThroughTheInstalledBackend() {
        final FakeBackend fake = new FakeBackend();
        WorldEditBackends.installBackend(fake);

        final BlockState stone = Blocks.STONE.defaultBlockState();
        final List<BlockChange> changes = List.of(
                new BlockChange(new BlockPos(1, 2, 3), stone,
                        null, Blocks.AIR.defaultBlockState()),
                new BlockChange(new BlockPos(4, 5, 6), stone, null, null));

        final WorldEditResult result = WorldEditor.applyBatch(
                null, changes, WorldEditOptions.silent(), 5L, 2L, false);

        assertEquals(1, fake.calls);
        assertEquals(changes, fake.lastChanges, "the editor passes the prepared batch unchanged");
        assertEquals(WorldEditOptions.silent(), fake.lastOptions);
        assertEquals(2, result.changed());
        assertEquals(5, result.visited());
        assertEquals(2, result.skipped());
        assertEquals(42, result.elapsedNanos());
    }

    @Test
    void emptyBatchDoesNotInvokeTheBackend() {
        final FakeBackend fake = new FakeBackend();
        WorldEditBackends.installBackend(fake);

        final WorldEditResult result = WorldEditor.applyBatch(
                null, List.of(), WorldEditOptions.defaults(), 0, 3, true);

        assertEquals(0, fake.calls);
        assertEquals(3, result.skipped());
        assertTrue(result.limitReached());
    }

    @Test
    void vanillaFallbackIsUsedOnlyWhenNoAvailableProviderExists() {
        assertEquals("vanilla", WorldEditBackends.active().id());
        assertTrue(WorldEditBackends.isFallback(WorldEditBackends.active()));

        WorldEditBackends.install(new WorldEditBackendProvider() {
            @Override
            public WorldEditBackend createBackend() {
                return new FakeBackend("unavailable") {
                    @Override
                    public boolean available() {
                        return false;
                    }
                };
            }

            @Override
            public int priority() {
                return 100;
            }
        });
        assertTrue(WorldEditBackends.isFallback(WorldEditBackends.active()),
                "an unavailable high-priority provider must not win");

        final FakeBackend available = new FakeBackend("available");
        WorldEditBackends.installBackend(available);
        assertEquals("available", WorldEditBackends.active().id());
    }

    private static class FakeBackend implements WorldEditBackend {
        private final String id;
        private int calls;
        private List<BlockChange> lastChanges;
        private WorldEditOptions lastOptions;

        private FakeBackend() {
            this("fake");
        }

        private FakeBackend(String id) {
            this.id = id;
        }

        @Override
        public String id() {
            return id;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public WorldEditResult apply(ServerLevel level, List<BlockChange> changes,
                                     WorldEditOptions options) {
            calls++;
            lastChanges = changes;
            lastOptions = options;
            return new WorldEditResult(changes.size(), changes.size(), 0, 0, 42, false);
        }
    }
}
