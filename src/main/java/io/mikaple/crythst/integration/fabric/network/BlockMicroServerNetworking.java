package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateEvent;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.ScheduledTickScanner;
import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;
import io.mikaple.crythst.network.blockmicro.BlockMicroProtocol;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server side of the block-micro timeline protocol.
 *
 * <p>Only players with gamemaster permission may request the timeline or move
 * its cursor. The server owns the recorder cursor; the client never decides
 * where a step lands.</p>
 */
public final class BlockMicroServerNetworking {
    /** Maximum pending scheduled ticks sent in one snapshot. */
    private static final int SCHEDULED_TICK_LIMIT = 512;
    /** How often pending scheduled ticks are pushed while a session is active. */
    private static final long SCHEDULED_TICK_INTERVAL = 5L;

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private BlockMicroServerNetworking() {
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        BlockMicroProtocol.register();
        ServerTickEvents.END_LEVEL_TICK.register(BlockMicroServerNetworking::onEndLevelTick);
        ServerPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.RequestC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final net.minecraft.server.MinecraftServer server = player.level().getServer();
                    if (server != null) {
                        server.execute(() -> sendTimeline(player));
                    }
                });
        ServerPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.StepC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final int delta = payload.delta();
                    final net.minecraft.server.MinecraftServer server = player.level().getServer();
                    if (server == null) {
                        return;
                    }
                    server.execute(() -> {
                        if (!allowed(player)) {
                            return;
                        }
                        BlockUpdateRecorder.step(player.level(), delta);
                        sendTimeline(player);
                    });
                });
        ServerPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.JumpC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final int row = payload.row();
                    final net.minecraft.server.MinecraftServer server = player.level().getServer();
                    if (server == null) {
                        return;
                    }
                    server.execute(() -> {
                        if (!allowed(player)) {
                            return;
                        }
                        BlockUpdateRecorder.jump(player.level(), row);
                        sendTimeline(player);
                    });
                });
    }

    /** Sends the current timeline to every permitted player in a level. */
    public static void broadcast(ServerLevel level) {
        for (ServerPlayer player : List.copyOf(level.players())) {
            sendTimeline(player);
        }
    }

    /** Sends one player the current timeline snapshot. */
    public static void sendTimeline(ServerPlayer player) {
        if (player == null || !allowed(player)) {
            return;
        }
        final ServerLevel level = player.level();
        if (ServerPlayNetworking.canSend(player, BlockMicroPayloads.TimelineS2C.TYPE)) {
            final BlockUpdateRecorder.Status status = BlockUpdateRecorder.status(level);
            final List<BlockMicroPayloads.Row> rows = rows(level);
            ServerPlayNetworking.send(player, new BlockMicroPayloads.TimelineS2C(
                    status.regionName() == null ? "" : status.regionName(),
                    status.cursor(), status.recording(), rows.size(), rows));
        }
        sendScheduledTicks(player);
    }

    private static List<BlockMicroPayloads.Row> rows(ServerLevel level) {
        final List<BlockUpdateEvent> events = BlockUpdateRecorder.flatten(level);
        final List<BlockMicroPayloads.Row> rows = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            final BlockUpdateEvent event = events.get(i);
            rows.add(new BlockMicroPayloads.Row(i, event.sequence(), event.gameTime(),
                    event.kind().ordinal(), event.pos(), event.source(), event.describeBody(),
                    event.phase(), event.depth(), event.detail()));
        }
        return rows;
    }

    /** Sends one player the pending scheduled ticks for the active region. */
    public static void sendScheduledTicks(ServerPlayer player) {
        if (player == null || !allowed(player)
                || !ServerPlayNetworking.canSend(player,
                BlockMicroPayloads.ScheduledTicksS2C.TYPE)) {
            return;
        }
        final ServerLevel level = player.level();
        final String regionName = BlockUpdateRecorder.activeRegion(level);
        if (regionName == null) {
            return;
        }
        final WorldRegion region = WorldRuntime.get(level).region(regionName).orElse(null);
        if (region == null) {
            return;
        }
        final List<BlockMicroPayloads.ScheduledTickView> ticks = ScheduledTickScanner.scan(
                level, region.bounds(), level.getGameTime(), SCHEDULED_TICK_LIMIT);
        ServerPlayNetworking.send(player, new BlockMicroPayloads.ScheduledTicksS2C(
                regionName, level.getGameTime(), ticks));
    }

    private static void onEndLevelTick(ServerLevel level) {
        if (level.getGameTime() % SCHEDULED_TICK_INTERVAL != 0L
                || BlockUpdateRecorder.activeRegion(level) == null) {
            return;
        }
        for (ServerPlayer player : List.copyOf(level.players())) {
            sendScheduledTicks(player);
        }
    }

    private static boolean allowed(ServerPlayer player) {
        return player.createCommandSourceStack().permissions()
                .hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }
}
