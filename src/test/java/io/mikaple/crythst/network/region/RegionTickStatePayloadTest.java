package io.mikaple.crythst.network.region;

import io.mikaple.crythst.api.world.RegionBounds;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionTickStatePayloadTest {
    private static final Identifier OVERWORLD =
            Identifier.fromNamespaceAndPath("minecraft", "overworld");

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void roundTripsXzOnlyAndFullBounds() {
        final RegionTickState flat = new RegionTickState(
                "flat", RegionBounds.xzOnly(-5, 2, 10, 20), true, true, 10.0F,
                3, 4, 123.5, true,
                true, 2, 4,
                List.of("entity", "block_entity", "random"),
                List.of("random"),
                "region=flat microStep=2");
        final RegionTickState cube = new RegionTickState(
                "cube", new RegionBounds(1, 2, 3, 4, 5, 6), true, false, 40.0F,
                0, 0, 0.25, false,
                false, -1, 0, List.of(), List.of(), "");
        final RegionTickStatePayload payload = new RegionTickStatePayload(
                7L, false, OVERWORLD, 42L, List.of(flat, cube));

        final RegionTickStatePayload decoded = roundTrip(
                RegionTickStatePayload.STREAM_CODEC, payload);

        assertEquals(RegionTickSyncProtocol.VERSION, decoded.version());
        assertEquals(7L, decoded.sequence());
        assertFalse(decoded.fullSnapshot());
        assertEquals(OVERWORLD, decoded.dimension());
        assertEquals(42L, decoded.serverGameTime());
        assertEquals(2, decoded.regions().size());
        assertEquals(flat, decoded.regions().get(0));
        assertFalse(decoded.regions().get(0).bounds().hasYRange());
        assertTrue(decoded.regions().get(0).visualize());
        assertTrue(decoded.regions().get(0).microEnabled());
        assertEquals(2, decoded.regions().get(0).microStep());
        assertEquals(4, decoded.regions().get(0).microSubSteps());
        assertEquals(List.of("entity", "block_entity", "random"),
                decoded.regions().get(0).microOrder());
        assertEquals(List.of("random"), decoded.regions().get(0).microDue());
        assertEquals("region=flat microStep=2", decoded.regions().get(0).microLast());
        assertEquals(cube, decoded.regions().get(1));
        assertTrue(decoded.regions().get(1).bounds().hasYRange());
        assertFalse(decoded.regions().get(1).visualize());
        assertFalse(decoded.regions().get(1).microEnabled());
        assertEquals(-1, decoded.regions().get(1).microStep());
        assertEquals(0, decoded.regions().get(1).microSubSteps());
        assertEquals(List.of(), decoded.regions().get(1).microOrder());
        assertEquals(List.of(), decoded.regions().get(1).microDue());
        assertEquals("", decoded.regions().get(1).microLast());
    }

    @Test
    void rejectsUnsupportedVersionAndDuplicateOrInvalidStates() {
        assertThrows(IllegalArgumentException.class, () -> new RegionTickStatePayload(
                RegionTickSyncProtocol.VERSION + 1, 1L, true, OVERWORLD, 0L, List.of()));

        final RegionTickState state = new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, 20.0F, 0, 0, 0.0, false,
                false, -1, 0, List.of(), List.of(), "");
        assertThrows(IllegalArgumentException.class, () -> new RegionTickStatePayload(
                1L, true, OVERWORLD, 0L, List.of(state, state)));
        assertThrows(IllegalArgumentException.class, () -> new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, Float.NaN, 0, 0, 0.0, false,
                false, -1, 0, List.of(), List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, 20.0F, -1, 0, 0.0, false,
                false, -1, 0, List.of(), List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, 20.0F, 0, 0, Double.NaN, false,
                false, -1, 0, List.of(), List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, 20.0F, 0, 0, 0.0, false,
                false, -1, 0,
                Collections.nCopies(RegionTickSyncProtocol.MAX_MICRO_PHASES + 1, "entity"),
                List.of(), ""));
        assertThrows(IllegalArgumentException.class, () -> new RegionTickState(
                "r", RegionBounds.xzOnly(0, 0, 1, 1), true, false, 20.0F, 0, 0, 0.0, false,
                false, -1, 0,
                List.of("x".repeat(RegionTickSyncProtocol.MAX_MICRO_STRING_LENGTH + 1)),
                List.of(), ""));
    }

    @Test
    void emptyFullSnapshotIsAllowedForClearing() {
        final RegionTickStatePayload payload = new RegionTickStatePayload(
                1L, true, OVERWORLD, 0L, List.of());
        final RegionTickStatePayload decoded = roundTrip(
                RegionTickStatePayload.STREAM_CODEC, payload);
        assertTrue(decoded.fullSnapshot());
        assertEquals(0, decoded.regions().size());
    }

    private static <T> T roundTrip(StreamCodec<FriendlyByteBuf, T> codec, T payload) {
        final ByteBuf output = Unpooled.buffer();
        try {
            final FriendlyByteBuf writer = new FriendlyByteBuf(output);
            codec.encode(writer, payload);
            final byte[] bytes = new byte[output.readableBytes()];
            output.readBytes(bytes);
            final ByteBuf input = Unpooled.wrappedBuffer(bytes);
            try {
                return codec.decode(new FriendlyByteBuf(input));
            } finally {
                input.release();
            }
        } finally {
            output.release();
        }
    }
}
