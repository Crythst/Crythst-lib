package io.mikaple.crythst.network.region;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.RegionBounds;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Server-to-client region tick state.
 *
 * <p>{@code fullSnapshot=true} replaces the client's known regions for this
 * dimension (join, recovery, addition/removal). A delta only upserts the listed
 * regions. {@code sequence} is a monotonic server-wide token: clients reject a
 * payload whose sequence is not strictly newer than the last applied one, which
 * makes late/out-of-order deliveries harmless. {@code serverGameTime} is sent
 * for diagnostics and regression detection; the client snaps to the payload
 * rather than extrapolating backwards.</p>
 */
public record RegionTickStatePayload(
        int version,
        long sequence,
        boolean fullSnapshot,
        Identifier dimension,
        long serverGameTime,
        List<RegionTickState> regions
) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<RegionTickStatePayload> TYPE =
            new CustomPacketPayload.Type<>(
                    Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "region_tick_state"));

    public static final StreamCodec<FriendlyByteBuf, RegionTickStatePayload> STREAM_CODEC =
            StreamCodec.of(RegionTickStatePayload::write, RegionTickStatePayload::read);

    public RegionTickStatePayload {
        if (version != RegionTickSyncProtocol.VERSION) {
            throw new IllegalArgumentException("unsupported region tick protocol version " + version);
        }
        if (sequence < 0L) {
            throw new IllegalArgumentException("sequence must be non-negative: " + sequence);
        }
        dimension = Objects.requireNonNull(dimension, "dimension");
        regions = List.copyOf(regions);
        if (regions.size() > RegionTickSyncProtocol.MAX_REGIONS_PER_PAYLOAD) {
            throw new IllegalArgumentException(
                    "too many region states: " + regions.size());
        }
        final Set<String> names = new HashSet<>();
        for (RegionTickState region : regions) {
            if (region == null) {
                throw new IllegalArgumentException("region state must not be null");
            }
            if (!names.add(region.name())) {
                throw new IllegalArgumentException("duplicate region state: " + region.name());
            }
        }
    }

    /** Convenience constructor using the current protocol version. */
    public RegionTickStatePayload(long sequence, boolean fullSnapshot, Identifier dimension,
                                  long serverGameTime, List<RegionTickState> regions) {
        this(RegionTickSyncProtocol.VERSION, sequence, fullSnapshot, dimension, serverGameTime, regions);
    }

    private static void write(FriendlyByteBuf buf, RegionTickStatePayload payload) {
        buf.writeVarInt(payload.version());
        buf.writeVarLong(payload.sequence());
        buf.writeBoolean(payload.fullSnapshot());
        buf.writeIdentifier(payload.dimension());
        buf.writeVarLong(payload.serverGameTime());
        buf.writeVarInt(payload.regions().size());
        for (RegionTickState region : payload.regions()) {
            buf.writeUtf(region.name(), RegionTickSyncProtocol.MAX_REGION_NAME_LENGTH);
            final RegionBounds bounds = region.bounds();
            buf.writeInt(bounds.west());
            buf.writeInt(bounds.north());
            buf.writeInt(bounds.east());
            buf.writeInt(bounds.south());
            buf.writeBoolean(bounds.hasYRange());
            buf.writeInt(bounds.minY());
            buf.writeInt(bounds.maxY());
            buf.writeBoolean(region.enabled());
            buf.writeBoolean(region.frozen());
            buf.writeFloat(region.rate());
            buf.writeVarInt(region.sprintTicks());
            buf.writeVarInt(region.stepTicks());
            buf.writeDouble(region.animationTicks());
            buf.writeBoolean(region.visualize());
            buf.writeBoolean(region.microEnabled());
            buf.writeVarInt(region.microStep());
            buf.writeVarInt(region.microSubSteps());
            writeMicroIds(buf, region.microOrder());
            writeMicroIds(buf, region.microDue());
            buf.writeUtf(region.microLast(), RegionTickSyncProtocol.MAX_MICRO_RESULT_LENGTH);
        }
    }

    private static RegionTickStatePayload read(FriendlyByteBuf buf) {
        final int version = buf.readVarInt();
        if (version != RegionTickSyncProtocol.VERSION) {
            throw new DecoderException("unsupported region tick protocol version " + version);
        }
        final long sequence = buf.readVarLong();
        if (sequence < 0L) {
            throw new DecoderException("invalid region tick sequence " + sequence);
        }
        final boolean fullSnapshot = buf.readBoolean();
        final Identifier dimension = buf.readIdentifier();
        final long serverGameTime = buf.readVarLong();
        final int count = buf.readVarInt();
        if (count < 0 || count > RegionTickSyncProtocol.MAX_REGIONS_PER_PAYLOAD) {
            throw new DecoderException("invalid region state count " + count);
        }
        final List<RegionTickState> regions = new ArrayList<>(count);
        try {
            for (int i = 0; i < count; i++) {
                final String name = buf.readUtf(RegionTickSyncProtocol.MAX_REGION_NAME_LENGTH);
                final int west = readCoordinate(buf, "west");
                final int north = readCoordinate(buf, "north");
                final int east = readCoordinate(buf, "east");
                final int south = readCoordinate(buf, "south");
                final boolean hasYRange = buf.readBoolean();
                final int minY = readCoordinate(buf, "minY");
                final int maxY = readCoordinate(buf, "maxY");
                final boolean enabled = buf.readBoolean();
                final boolean frozen = buf.readBoolean();
                final float rate = buf.readFloat();
                final int sprintTicks = buf.readVarInt();
                final int stepTicks = buf.readVarInt();
                final double animationTicks = buf.readDouble();
                final boolean visualize = buf.readBoolean();
                final boolean microEnabled = buf.readBoolean();
                final int microStep = buf.readVarInt();
                final int microSubSteps = buf.readVarInt();
                final List<String> microOrder = readMicroIds(buf, "micro order");
                final List<String> microDue = readMicroIds(buf, "micro due");
                final String microLast = buf.readUtf(
                        RegionTickSyncProtocol.MAX_MICRO_RESULT_LENGTH);
                regions.add(new RegionTickState(
                        name,
                        new RegionBounds(west, north, east, south, minY, maxY, hasYRange),
                        enabled, frozen, rate, sprintTicks, stepTicks, animationTicks,
                        visualize, microEnabled, microStep, microSubSteps,
                        microOrder, microDue, microLast));
            }
            return new RegionTickStatePayload(
                    version, sequence, fullSnapshot, dimension, serverGameTime, regions);
        } catch (IllegalArgumentException e) {
            throw new DecoderException("invalid region tick state payload", e);
        }
    }

    private static void writeMicroIds(FriendlyByteBuf buf, List<String> ids) {
        buf.writeVarInt(ids.size());
        for (String id : ids) {
            buf.writeUtf(id, RegionTickSyncProtocol.MAX_MICRO_STRING_LENGTH);
        }
    }

    private static List<String> readMicroIds(FriendlyByteBuf buf, String label) {
        final int count = buf.readVarInt();
        if (count < 0 || count > RegionTickSyncProtocol.MAX_MICRO_PHASES) {
            throw new DecoderException("invalid " + label + " count " + count);
        }
        final List<String> ids = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            ids.add(buf.readUtf(RegionTickSyncProtocol.MAX_MICRO_STRING_LENGTH));
        }
        return ids;
    }

    private static int readCoordinate(FriendlyByteBuf buf, String label) {
        final int value = buf.readInt();
        if (value < -RegionTickSyncProtocol.MAX_COORDINATE
                || value > RegionTickSyncProtocol.MAX_COORDINATE) {
            throw new DecoderException("invalid " + label + " coordinate " + value);
        }
        return value;
    }

    @Override
    public CustomPacketPayload.Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
