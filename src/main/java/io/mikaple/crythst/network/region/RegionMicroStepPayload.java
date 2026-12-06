package io.mikaple.crythst.network.region;

import io.mikaple.crythst.Crythst;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

/**
 * Client-to-server request to advance one region by a number of micro-steps.
 *
 * <p>The server remains authoritative: it validates the sender's permission and
 * the region's state (enabled, micro-timing on, frozen) before executing any
 * sub-tick. {@code count} is clamped to {@code 1..256} by the receiver.</p>
 */
public final class RegionMicroStepPayload {
    /** Same bound as {@code WorldRegion.MAX_NAME_LENGTH}. */
    public static final int MAX_REGION_LENGTH = 64;

    private RegionMicroStepPayload() {
    }

    /** Requests {@code count} micro-steps for {@code region}. */
    public record RegionMicroStepC2S(String region, int count)
            implements CustomPacketPayload {
        public static final CustomPacketPayload.Type<RegionMicroStepC2S> TYPE =
                new CustomPacketPayload.Type<>(
                        Identifier.fromNamespaceAndPath(
                                Crythst.MOD_ID, "region_micro_step"));

        public static final StreamCodec<FriendlyByteBuf, RegionMicroStepC2S> STREAM_CODEC =
                StreamCodec.of(RegionMicroStepPayload::write,
                        RegionMicroStepPayload::read);

        public RegionMicroStepC2S {
            region = region == null ? "" : region;
        }

        @Override
        public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void write(FriendlyByteBuf buf, RegionMicroStepC2S payload) {
        buf.writeUtf(payload.region(), MAX_REGION_LENGTH);
        buf.writeVarInt(payload.count());
    }

    private static RegionMicroStepC2S read(FriendlyByteBuf buf) {
        return new RegionMicroStepC2S(buf.readUtf(MAX_REGION_LENGTH), buf.readVarInt());
    }
}
