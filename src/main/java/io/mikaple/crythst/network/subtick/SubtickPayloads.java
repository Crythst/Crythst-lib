package io.mikaple.crythst.network.subtick;

import io.mikaple.crythst.Crythst;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Client/server messages for live subtick observation and stepping.
 *
 * <p>The server is authoritative. Clients only request the current live
 * snapshot or ask the manager to execute controlled steps immediately; the
 * server pushes a fresh snapshot after each step and whenever a live tick
 * changes the active snapshot.</p>
 */
public final class SubtickPayloads {
    /** Bumped when the wire layout changes incompatibly. */
    public static final int VERSION = 7;

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Crythst.MOD_ID, path);
    }

    /** One live event in the current step/tick snapshot. */
    public record Event(int index, int sequence, long tick, int kind, BlockPos pos,
                        BlockPos source, String label, String phase, int depth,
                        String detail) {
        public Event {
            phase = phase == null ? "" : phase;
            detail = detail == null ? "" : detail;
        }

        public static final StreamCodec<FriendlyByteBuf, Event> CODEC = StreamCodec.of(
                (buf, event) -> {
                    buf.writeVarInt(event.index());
                    buf.writeVarInt(event.sequence());
                    buf.writeVarLong(event.tick());
                    buf.writeByte(event.kind());
                    buf.writeBlockPos(event.pos());
                    buf.writeBoolean(event.source() != null);
                    if (event.source() != null) {
                        buf.writeBlockPos(event.source());
                    }
                    buf.writeUtf(event.label(), 512);
                    buf.writeUtf(event.phase(), 64);
                    buf.writeVarInt(event.depth());
                    buf.writeUtf(event.detail(), 512);
                },
                buf -> new Event(
                        buf.readVarInt(),
                        buf.readVarInt(),
                        buf.readVarLong(),
                        buf.readByte(),
                        buf.readBlockPos(),
                        buf.readBoolean() ? buf.readBlockPos() : null,
                        buf.readUtf(512),
                        buf.readUtf(64),
                        buf.readVarInt(),
                        buf.readUtf(512)));
    }

    /** Live snapshot of the active region subtick session. */
    public record StateS2C(String region, boolean active, long update, long tick,
                           boolean autoStep, int autoDelayMillis,
                           boolean autoStopOnBlockChange, boolean autoNextTick,
                           int totalEvents, List<Event> events)
            implements CustomPacketPayload {
        public static final Type<StateS2C> TYPE =
                new Type<>(id("subtick_state"));
        public static final StreamCodec<FriendlyByteBuf, StateS2C> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.region(), 64);
                    buf.writeBoolean(payload.active());
                    buf.writeVarLong(payload.update());
                    buf.writeVarLong(payload.tick());
                    buf.writeBoolean(payload.autoStep());
                    buf.writeVarInt(payload.autoDelayMillis());
                    buf.writeBoolean(payload.autoStopOnBlockChange());
                    buf.writeBoolean(payload.autoNextTick());
                    buf.writeVarInt(payload.totalEvents());
                    buf.writeVarInt(payload.events().size());
                    for (Event event : payload.events()) {
                        Event.CODEC.encode(buf, event);
                    }
                },
                buf -> {
                    final String region = buf.readUtf(64);
                    final boolean active = buf.readBoolean();
                    final long update = buf.readVarLong();
                    final long tick = buf.readVarLong();
                    final boolean autoStep = buf.readBoolean();
                    final int autoDelayMillis = buf.readVarInt();
                    final boolean autoStopOnBlockChange = buf.readBoolean();
                    final boolean autoNextTick = buf.readBoolean();
                    final int totalEvents = buf.readVarInt();
                    final int count = buf.readVarInt();
                    final List<Event> events = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        events.add(Event.CODEC.decode(buf));
                    }
                    return new StateS2C(region, active, update, tick, autoStep,
                            autoDelayMillis, autoStopOnBlockChange, autoNextTick,
                            totalEvents, events);
                });

        public StateS2C {
            events = List.copyOf(events);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** One pending scheduled block or fluid tick. */
    public record ScheduledTickView(BlockPos pos, long triggerIn, int priority,
                                    long subOrder, boolean fluid, String type) {
        public static final StreamCodec<FriendlyByteBuf, ScheduledTickView> CODEC =
                StreamCodec.of(
                        (buf, view) -> {
                            buf.writeBlockPos(view.pos());
                            buf.writeVarLong(view.triggerIn());
                            buf.writeVarInt(view.priority());
                            buf.writeVarLong(view.subOrder());
                            buf.writeBoolean(view.fluid());
                            buf.writeUtf(view.type(), 128);
                        },
                        buf -> new ScheduledTickView(
                                buf.readBlockPos(),
                                buf.readVarLong(),
                                buf.readVarInt(),
                                buf.readVarLong(),
                                buf.readBoolean(),
                                buf.readUtf(128)));

        public ScheduledTickView {
            type = type == null ? "" : type;
        }
    }

    /** Pending scheduled ticks for the active subtick region. */
    public record ScheduledTicksS2C(String region, long gameTime,
                                    List<ScheduledTickView> ticks)
            implements CustomPacketPayload {
        public static final Type<ScheduledTicksS2C> TYPE =
                new Type<>(id("subtick_scheduled_ticks"));
        public static final StreamCodec<FriendlyByteBuf, ScheduledTicksS2C> CODEC =
                StreamCodec.of(
                        (buf, payload) -> {
                            buf.writeUtf(payload.region(), 64);
                            buf.writeVarLong(payload.gameTime());
                            buf.writeVarInt(payload.ticks().size());
                            for (ScheduledTickView tick : payload.ticks()) {
                                ScheduledTickView.CODEC.encode(buf, tick);
                            }
                        },
                        buf -> {
                            final String region = buf.readUtf(64);
                            final long gameTime = buf.readVarLong();
                            final int count = buf.readVarInt();
                            final List<ScheduledTickView> ticks = new ArrayList<>(count);
                            for (int i = 0; i < count; i++) {
                                ticks.add(ScheduledTickView.CODEC.decode(buf));
                            }
                            return new ScheduledTicksS2C(region, gameTime, ticks);
                        });

        public ScheduledTicksS2C {
            ticks = List.copyOf(ticks);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client asks for a fresh state snapshot. */
    public record RequestC2S() implements CustomPacketPayload {
        public static final RequestC2S INSTANCE = new RequestC2S();
        public static final Type<RequestC2S> TYPE =
                new Type<>(id("subtick_request"));
        public static final StreamCodec<FriendlyByteBuf, RequestC2S> CODEC =
                StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client asks the manager to execute controlled steps immediately. */
    public record StepC2S(String region, int count) implements CustomPacketPayload {
        public static final Type<StepC2S> TYPE =
                new Type<>(id("subtick_step"));
        public static final StreamCodec<FriendlyByteBuf, StepC2S> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.region(), 64);
                    buf.writeVarInt(payload.count());
                },
                buf -> new StepC2S(buf.readUtf(64), buf.readVarInt()));

        public StepC2S {
            region = region == null ? "" : region;
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private SubtickPayloads() {
    }
}
