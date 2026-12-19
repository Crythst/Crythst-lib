package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.api.perm.CrythstPermissions;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickControl;
import io.mikaple.crythst.integration.minecraft.world.RegionTickManager;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import io.mikaple.crythst.integration.minecraft.world.subtick.ScheduledTickScanner;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvent;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickSession;
import io.mikaple.crythst.network.subtick.SubtickPayloads;
import io.mikaple.crythst.network.subtick.SubtickProtocol;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server side of the live subtick protocol.
 */
public final class SubtickServerNetworking {
    private static final int SCHEDULED_TICK_LIMIT = 512;
    private static final long SCHEDULED_TICK_INTERVAL = 5L;

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final Map<ServerLevel, Long> LAST_SENT_REVISION = new HashMap<>();
    private static final java.util.Set<ServerLevel> HAD_ACTIVE_SESSION =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    private SubtickServerNetworking() {
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        SubtickProtocol.register();
        ServerTickEvents.END_LEVEL_TICK.register(SubtickServerNetworking::onEndLevelTick);
        ServerLevelEvents.UNLOAD.register((server, level) -> {
            LAST_SENT_REVISION.remove(level);
            HAD_ACTIVE_SESSION.remove(level);
        });
        ServerPlayNetworking.registerGlobalReceiver(SubtickPayloads.RequestC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final MinecraftServer server = player.level().getServer();
                    if (server != null) {
                        server.execute(() -> {
                            if (canObserve(player)) {
                                sendState(player);
                                sendScheduledTicks(player);
                            }
                        });
                    }
                });
        ServerPlayNetworking.registerGlobalReceiver(SubtickPayloads.StepC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final MinecraftServer server = player.level().getServer();
                    if (server == null) {
                        return;
                    }
                    server.execute(() -> {
                        if (!allowed(player)) {
                            return;
                        }
                        step(player, payload);
                    });
                });
    }

    private static void step(ServerPlayer player, SubtickPayloads.StepC2S payload) {
        final ServerLevel level = player.level();
        final WorldRuntime runtime = WorldRuntime.get(level);
        final RegionTickManager manager = runtime.tickManager();
        SubtickSession session = manager.activeSession(payload.region());
        if (session == null) {
            for (WorldRegion active : manager.activeSubtickRegions()) {
                session = manager.activeSession(active.name());
                if (session != null) {
                    break;
                }
            }
        }
        if (session == null) {
            return;
        }
        final WorldRegion region = runtime.region(session.regionName()).orElse(null);
        if (region == null || !region.enabled()) {
            return;
        }
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.frozen()) {
            return;
        }
        final int count = Math.max(1, Math.min(256, payload.count()));
        try {
            manager.stepUpdatesNow(region, count);
        } catch (RuntimeException error) {
            return;
        }
        broadcast(level);
    }

    /** Sends the current live state to every permitted player in a level. */
    public static void broadcast(ServerLevel level) {
        if (level == null) {
            return;
        }
        for (ServerPlayer player : List.copyOf(level.players())) {
            sendState(player);
            sendScheduledTicks(player);
        }
        final WorldRuntime runtime = WorldRuntime.getIfPresent(level);
        if (runtime != null) {
            LAST_SENT_REVISION.put(level, runtime.tickManager().subtickRevision());
            if (runtime.tickManager().hasActiveSubtick()) {
                HAD_ACTIVE_SESSION.add(level);
            }
        }
    }

    private static void sendState(ServerPlayer player) {
        if (!canObserve(player)) {
            return;
        }
        final WorldRuntime runtime = WorldRuntime.getIfPresent(player.level());
        final RegionTickManager manager = runtime == null ? null : runtime.tickManager();
        SubtickSession session = null;
        if (manager != null) {
            for (WorldRegion region : manager.activeSubtickRegions()) {
                session = manager.activeSession(region.name());
                if (session != null) {
                    break;
                }
            }
        }
        if (session == null) {
            ServerPlayNetworking.send(player, new SubtickPayloads.StateS2C("", false,
                    0L, 0L, false, 100, true, 0, List.of()));
            return;
        }
        HAD_ACTIVE_SESSION.add(player.level());
        final List<SubtickEvent> events = session.events();
        final List<SubtickPayloads.Event> rows = new ArrayList<>(events.size());
        for (int i = 0; i < events.size(); i++) {
            final SubtickEvent event = events.get(i);
            rows.add(new SubtickPayloads.Event(i, event.sequence(), event.gameTime(),
                    event.kind().ordinal(), event.pos(), event.source(),
                    event.describeBody(), event.phase(), event.depth(), event.detail()));
        }
        ServerPlayNetworking.send(player, new SubtickPayloads.StateS2C(
                session.regionName(), session.active(), session.update(),
                session.gameTime(), session.autoStepEnabled(),
                session.autoDelayMillis(), session.autoStopOnBlockChange(),
                rows.size(), rows));
    }

    private static void sendScheduledTicks(ServerPlayer player) {
        if (player == null
                || !ServerPlayNetworking.canSend(player, SubtickPayloads.ScheduledTicksS2C.TYPE)) {
            return;
        }
        final ServerLevel level = player.level();
        final WorldRuntime runtime = WorldRuntime.getIfPresent(level);
        if (runtime == null) {
            return;
        }
        final RegionTickManager manager = runtime.tickManager();
        WorldRegion region = null;
        for (WorldRegion active : manager.activeSubtickRegions()) {
            region = active;
            break;
        }
        if (region == null) {
            ServerPlayNetworking.send(player,
                    new SubtickPayloads.ScheduledTicksS2C("", level.getGameTime(), List.of()));
            return;
        }
        final List<SubtickPayloads.ScheduledTickView> ticks = ScheduledTickScanner.scan(
                level, region.bounds(), level.getGameTime(), SCHEDULED_TICK_LIMIT);
        ServerPlayNetworking.send(player, new SubtickPayloads.ScheduledTicksS2C(
                region.name(), level.getGameTime(), ticks));
    }

    private static void onEndLevelTick(ServerLevel level) {
        final WorldRuntime runtime = WorldRuntime.getIfPresent(level);
        if (runtime == null) {
            return;
        }
        final RegionTickManager manager = runtime.tickManager();
        if (manager.hasActiveSubtick()) {
            HAD_ACTIVE_SESSION.add(level);
            final long revision = manager.subtickRevision();
            final long last = LAST_SENT_REVISION.getOrDefault(level, Long.MIN_VALUE);
            if (revision != last) {
                for (ServerPlayer player : List.copyOf(level.players())) {
                    sendState(player);
                }
                LAST_SENT_REVISION.put(level, revision);
            }
            if (level.getGameTime() % SCHEDULED_TICK_INTERVAL == 0L) {
                for (ServerPlayer player : List.copyOf(level.players())) {
                    sendScheduledTicks(player);
                }
            }
        } else {
            final boolean sent = LAST_SENT_REVISION.remove(level) != null;
            final boolean hadActive = HAD_ACTIVE_SESSION.remove(level);
            if (sent || hadActive) {
                // Also clears clients when a session was deactivated outside
                // the stop command (region removed/disabled/unfrozen).
                for (ServerPlayer player : List.copyOf(level.players())) {
                    sendState(player);
                    sendScheduledTicks(player);
                }
            }
        }
    }

    private static boolean canObserve(ServerPlayer player) {
        return player != null
                && ServerPlayNetworking.canSend(player, SubtickPayloads.StateS2C.TYPE);
    }

    /**
     * Whether the player may drive the live session from the client screen.
     *
     * <p>Observation of the live snapshot is channel-based (every Crythst
     * client in the level receives it, matching region tick-state sync). Only
     * explicit mutation through {@code StepC2S} keeps the command permission
     * gate, with the Crythst region permissions accepted in addition to
     * vanilla gamemaster.</p>
     */
    private static boolean allowed(ServerPlayer player) {
        if (player == null) {
            return false;
        }
        return CrythstPermissions.allowedAny(player.createCommandSourceStack(),
                "crythst.world.region", "crythst.world.region.tick");
    }
}
