package io.mikaple.crythst.network.blockmicro;

import io.mikaple.crythst.Crythst;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

/**
 * Client/server messages for the block-micro timeline.
 *
 * <p>The server is authoritative for recording and for the cursor; the client
 * only asks for a snapshot or moves the cursor. Rows are intentionally
 * compact: index, game tick, kind ordinal, position, optional source and a
 * human-readable label.</p>
 */
public final class BlockMicroPayloads {
    /** Bumped when the wire layout changes incompatibly. */
    public static final int VERSION = 3;

    private static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(Crythst.MOD_ID, path);
    }

    /** One flattened timeline row. */
    public record Row(int index, int sequence, long tick, int kind, BlockPos pos,
                      BlockPos source, String label, String phase, int depth,
                      String detail) {
        public Row {
            phase = phase == null ? "" : phase;
            detail = detail == null ? "" : detail;
        }

        public static final StreamCodec<FriendlyByteBuf, Row> CODEC = StreamCodec.of(
                (buf, row) -> {
                    buf.writeVarInt(row.index());
                    buf.writeVarInt(row.sequence());
                    buf.writeVarLong(row.tick());
                    buf.writeByte(row.kind());
                    buf.writeBlockPos(row.pos());
                    buf.writeBoolean(row.source() != null);
                    if (row.source() != null) {
                        buf.writeBlockPos(row.source());
                    }
                    buf.writeUtf(row.label(), 512);
                    buf.writeUtf(row.phase(), 64);
                    buf.writeVarInt(row.depth());
                    buf.writeUtf(row.detail(), 512);
                },
                buf -> {
                    final int index = buf.readVarInt();
                    final int sequence = buf.readVarInt();
                    final long tick = buf.readVarLong();
                    final int kind = buf.readByte();
                    final BlockPos pos = buf.readBlockPos();
                    final BlockPos source = buf.readBoolean() ? buf.readBlockPos() : null;
                    final String label = buf.readUtf(512);
                    final String phase = buf.readUtf(64);
                    final int depth = buf.readVarInt();
                    final String detail = buf.readUtf(512);
                    return new Row(index, sequence, tick, kind, pos, source, label,
                            phase, depth, detail);
                });
    }

    /** Full snapshot, sent on request and after a step that changed the rows. */
    public record TimelineS2C(String region, int cursor, boolean recording,
                              int totalRows, List<Row> rows) implements CustomPacketPayload {
        public static final Type<TimelineS2C> TYPE =
                new Type<>(id("blockmicro_timeline"));
        public static final StreamCodec<FriendlyByteBuf, TimelineS2C> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.region(), 64);
                    buf.writeVarInt(payload.cursor());
                    buf.writeBoolean(payload.recording());
                    buf.writeVarInt(payload.totalRows());
                    buf.writeVarInt(payload.rows().size());
                    for (Row row : payload.rows()) {
                        Row.CODEC.encode(buf, row);
                    }
                },
                buf -> {
                    final String region = buf.readUtf(64);
                    final int cursor = buf.readVarInt();
                    final boolean recording = buf.readBoolean();
                    final int totalRows = buf.readVarInt();
                    final int count = buf.readVarInt();
                    final List<Row> rows = new ArrayList<>(count);
                    for (int i = 0; i < count; i++) {
                        rows.add(Row.CODEC.decode(buf));
                    }
                    return new TimelineS2C(region, cursor, recording, totalRows, rows);
                });

        public TimelineS2C {
            rows = List.copyOf(rows);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Cursor-only update after a step or jump. */
    public record CursorS2C(String region, int cursor, int totalRows, boolean recording,
                            Row current) implements CustomPacketPayload {
        public static final Type<CursorS2C> TYPE =
                new Type<>(id("blockmicro_cursor"));
        public static final StreamCodec<FriendlyByteBuf, CursorS2C> CODEC = StreamCodec.of(
                (buf, payload) -> {
                    buf.writeUtf(payload.region(), 64);
                    buf.writeVarInt(payload.cursor());
                    buf.writeVarInt(payload.totalRows());
                    buf.writeBoolean(payload.recording());
                    buf.writeBoolean(payload.current() != null);
                    if (payload.current() != null) {
                        Row.CODEC.encode(buf, payload.current());
                    }
                },
                buf -> {
                    final String region = buf.readUtf(64);
                    final int cursor = buf.readVarInt();
                    final int totalRows = buf.readVarInt();
                    final boolean recording = buf.readBoolean();
                    final Row current = buf.readBoolean() ? Row.CODEC.decode(buf) : null;
                    return new CursorS2C(region, cursor, totalRows, recording, current);
                });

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

    /** Pending scheduled ticks for the active session region. */
    public record ScheduledTicksS2C(String region, long gameTime,
                                    List<ScheduledTickView> ticks)
            implements CustomPacketPayload {
        public static final Type<ScheduledTicksS2C> TYPE =
                new Type<>(id("blockmicro_scheduled_ticks"));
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

    /** Client asks for a fresh timeline snapshot. */
    public record RequestC2S() implements CustomPacketPayload {
        public static final RequestC2S INSTANCE = new RequestC2S();
        public static final Type<RequestC2S> TYPE =
                new Type<>(id("blockmicro_request"));
        public static final StreamCodec<FriendlyByteBuf, RequestC2S> CODEC =
                StreamCodec.unit(INSTANCE);

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client steps the cursor forward (positive) or backward (negative). */
    public record StepC2S(int delta) implements CustomPacketPayload {
        public static final Type<StepC2S> TYPE =
                new Type<>(id("blockmicro_step"));
        public static final StreamCodec<FriendlyByteBuf, StepC2S> CODEC = StreamCodec.of(
                (buf, payload) -> buf.writeVarInt(payload.delta()),
                buf -> new StepC2S(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /** Client jumps to an absolute row index. */
    public record JumpC2S(int row) implements CustomPacketPayload {
        public static final Type<JumpC2S> TYPE =
                new Type<>(id("blockmicro_jump"));
        public static final StreamCodec<FriendlyByteBuf, JumpC2S> CODEC = StreamCodec.of(
                (buf, payload) -> buf.writeVarInt(payload.row()),
                buf -> new JumpC2S(buf.readVarInt()));

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private BlockMicroPayloads() {
    }
}
