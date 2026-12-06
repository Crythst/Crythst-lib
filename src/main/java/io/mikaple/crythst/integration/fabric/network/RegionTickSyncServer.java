package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.world.RegionMicroPlan;
import io.mikaple.crythst.api.world.RegionTickPhase;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickControl;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import io.mikaple.crythst.network.region.RegionTickState;
import io.mikaple.crythst.network.region.RegionTickStatePayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Server-side broadcaster for region tick state.
 *
 * <p>This class never changes region semantics. It observes the existing
 * {@link WorldRuntime} controls and publishes them to clients:</p>
 * <ul>
 *   <li>a full snapshot on join and whenever the set of regions changes;</li>
 *   <li>a small delta on structural changes (freeze/rate/bounds/enabled);</li>
 *   <li>a throttled refresh while sprint/step countdowns are active so clients
 *       cannot drift indefinitely from a stale prediction.</li>
 * </ul>
 *
 * <p>The animation anchor advances once per level tick: +1 for a step/sprint
 * pass, otherwise {@code rate / 20}. Frozen regions without steps do not
 * advance. This is purely observational and does not cause any world ticks.</p>
 */
public final class RegionTickSyncServer {
    private static final int ACTIVE_RESEND_TICKS = 10;

    private static final Map<ResourceKey<Level>, LevelState> LEVEL_STATES = new HashMap<>();
    private static final Map<UUID, PlayerState> PLAYER_STATES = new HashMap<>();
    private static final AtomicLong NEXT_SEQUENCE = new AtomicLong();
    private static final AtomicBoolean TICK_REGISTERED = new AtomicBoolean();

    private static boolean registered;
    private static long sentSnapshots;
    private static long sentDeltas;
    private static long sentRegions;
    private static long skippedPlayers;
    private static String lastError = "";

    private RegionTickSyncServer() {
    }

    public static void register() {
        if (registered) {
            return;
        }
        registered = true;

        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> onJoin(handler.getPlayer()));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> onDisconnect(handler.getPlayer()));
        ServerLifecycleEvents.SERVER_STARTED.register(server -> registerTickListeners());
        ServerLevelEvents.UNLOAD.register((server, level) -> LEVEL_STATES.remove(level.dimension()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> reset());
    }

    private static void registerTickListeners() {
        if (TICK_REGISTERED.compareAndSet(false, true)) {
            // Registered after RegionTickService, which is registered during
            // module activation before the server starts. The START hook sees
            // the step marker that RegionTickService sets.
            ServerTickEvents.START_LEVEL_TICK.register(RegionTickSyncServer::advanceAnimation);
            ServerTickEvents.END_SERVER_TICK.register(RegionTickSyncServer::tick);
        }
    }

    /** Sends a full snapshot immediately, for command-driven state changes. */
    public static void broadcastNow(ServerLevel level) {
        if (level == null || !worldRuntimeEnabled()) {
            return;
        }
        final Map<String, RegionTickState> current = snapshot(level);
        final long gameTime = level.getGameTime();
        for (ServerPlayer player : List.copyOf(level.players())) {
            if (player.level() != level || !canSend(player)) {
                continue;
            }
            sendFull(player, level, current, gameTime);
        }
    }

    private static void onJoin(ServerPlayer player) {
        if (player == null || !worldRuntimeEnabled()) {
            return;
        }
        final ServerLevel level = player.level();
        if (!canSend(player)) {
            skippedPlayers++;
            return;
        }
        sendFull(player, level, snapshot(level), level.getGameTime());
    }

    private static void onDisconnect(ServerPlayer player) {
        if (player != null) {
            PLAYER_STATES.remove(player.getUUID());
        }
    }

    private static void advanceAnimation(ServerLevel level) {
        if (!worldRuntimeEnabled()) {
            return;
        }
        final WorldRuntime runtime = WorldRuntime.get(level);
        final LevelState levelState = LEVEL_STATES.computeIfAbsent(
                level.dimension(), key -> new LevelState());
        final List<WorldRegion> regions = runtime.regions();
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (WorldRegion region : regions) {
            names.add(region.name());
            final RegionTickControl control = runtime.tickControl(region.name());
            double animation = levelState.animation.getOrDefault(region.name(), 0.0);
            if (region.enabled()) {
                if (control.steppingThisTick() || control.sprintTicks() > 0
                        || (control.microEnabled() && control.frozen()
                        && control.stepTicks() > 0)) {
                    animation += 1.0;
                } else if (!control.frozen()) {
                    animation += Math.max(0.0F, control.rate()) / RegionTickControl.DEFAULT_RATE;
                }
            }
            levelState.animation.put(region.name(), animation);
        }
        levelState.animation.keySet().retainAll(names);
    }

    private static void tick(MinecraftServer server) {
        if (!worldRuntimeEnabled()) {
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            final List<ServerPlayer> players = level.players();
            if (players.isEmpty()) {
                continue;
            }
            final Map<String, RegionTickState> current = snapshot(level);
            final long gameTime = level.getGameTime();
            for (ServerPlayer player : List.copyOf(players)) {
                if (player.level() != level) {
                    continue;
                }
                if (!canSend(player)) {
                    PLAYER_STATES.remove(player.getUUID());
                    skippedPlayers++;
                    continue;
                }
                final PlayerState state = PLAYER_STATES.computeIfAbsent(
                        player.getUUID(), id -> new PlayerState());
                if (!level.dimension().equals(state.dimension) || state.lastSent == null) {
                    sendFull(player, level, current, gameTime);
                    continue;
                }
                if (!state.lastSent.keySet().equals(current.keySet())) {
                    // Additions/removals need a full snapshot so clients can
                    // drop regions that no longer exist.
                    sendFull(player, level, current, gameTime);
                    continue;
                }

                final List<RegionTickState> changed = new ArrayList<>();
                boolean structural = false;
                boolean countersEnded = false;
                for (Map.Entry<String, RegionTickState> entry : current.entrySet()) {
                    final RegionTickState previous = state.lastSent.get(entry.getKey());
                    final RegionTickState now = entry.getValue();
                    if (previous == null || !previous.equals(now)) {
                        changed.add(now);
                    }
                    if (previous == null || !previous.sameStructure(now)) {
                        structural = true;
                    }
                    if (previous != null && previous.hasActiveCounters()
                            && !now.hasActiveCounters()) {
                        countersEnded = true;
                    }
                }

                if (changed.isEmpty()) {
                    continue;
                }
                final boolean active = hasActiveCounters(current);
                final boolean due = active
                        && gameTime - state.lastSentGameTime >= ACTIVE_RESEND_TICKS;
                if (structural || countersEnded) {
                    sendDelta(player, level, changed, gameTime);
                } else if (due) {
                    // Refresh all regions while a countdown is active; the
                    // client will snap its remaining ticks to this payload.
                    sendDelta(player, level, new ArrayList<>(current.values()), gameTime);
                }
            }
        }
    }

    private static Map<String, RegionTickState> snapshot(ServerLevel level) {
        final WorldRuntime runtime = WorldRuntime.get(level);
        final LevelState levelState = LEVEL_STATES.computeIfAbsent(
                level.dimension(), key -> new LevelState());
        final Map<String, RegionTickState> current = new LinkedHashMap<>();
        for (WorldRegion region : runtime.regions()) {
            final RegionTickControl control = runtime.tickControl(region.name());
            final RegionMicroPlan plan = control.microPlan();
            final int microStep = plan == null ? -1 : control.currentMicroStep();
            final List<String> microOrder = plan == null
                    ? List.of()
                    : plan.order().stream().map(RegionTickPhase::id).toList();
            final List<String> microDue = plan == null
                    ? List.of()
                    : plan.phasesAt(control.currentMicroStep()).stream()
                            .map(RegionTickPhase::id).toList();
            current.put(region.name(), new RegionTickState(
                    region.name(),
                    region.bounds(),
                    region.enabled(),
                    control.frozen(),
                    control.rate(),
                    control.sprintTicks(),
                    control.stepTicks(),
                    levelState.animation.getOrDefault(region.name(), 0.0),
                    control.visualize(),
                    control.microEnabled(),
                    microStep,
                    plan == null ? 0 : plan.subSteps(),
                    microOrder,
                    microDue,
                    control.lastMicroResult()));
        }
        return current;
    }

    private static boolean hasActiveCounters(Map<String, RegionTickState> states) {
        for (RegionTickState state : states.values()) {
            if (state.hasActiveCounters()) {
                return true;
            }
        }
        return false;
    }

    private static void sendFull(ServerPlayer player, ServerLevel level,
                                 Map<String, RegionTickState> current, long gameTime) {
        final RegionTickStatePayload payload = new RegionTickStatePayload(
                NEXT_SEQUENCE.incrementAndGet(), true, level.dimension().identifier(),
                gameTime, new ArrayList<>(current.values()));
        if (send(player, payload)) {
            sentSnapshots++;
            sentRegions += current.size();
            final PlayerState state = PLAYER_STATES.computeIfAbsent(
                    player.getUUID(), id -> new PlayerState());
            state.dimension = level.dimension();
            state.lastSent = new LinkedHashMap<>(current);
            state.lastSentGameTime = gameTime;
        }
    }

    private static void sendDelta(ServerPlayer player, ServerLevel level,
                                  List<RegionTickState> changed, long gameTime) {
        final RegionTickStatePayload payload = new RegionTickStatePayload(
                NEXT_SEQUENCE.incrementAndGet(), false, level.dimension().identifier(),
                gameTime, changed);
        if (send(player, payload)) {
            sentDeltas++;
            sentRegions += changed.size();
            final PlayerState state = PLAYER_STATES.computeIfAbsent(
                    player.getUUID(), id -> new PlayerState());
            state.dimension = level.dimension();
            if (state.lastSent == null) {
                state.lastSent = new LinkedHashMap<>();
            }
            for (RegionTickState region : changed) {
                state.lastSent.put(region.name(), region);
            }
            state.lastSentGameTime = gameTime;
        }
    }

    private static boolean send(ServerPlayer player, CustomPacketPayload payload) {
        try {
            ServerPlayNetworking.send(player, payload);
            return true;
        } catch (RuntimeException e) {
            lastError = payload.type().id() + ": " + e;
            Crythst.LOGGER.warn("Could not send region tick payload {} to {}",
                    payload.type().id(), player.getUUID(), e);
            return false;
        }
    }

    private static boolean canSend(ServerPlayer player) {
        try {
            return ServerPlayNetworking.canSend(player, RegionTickStatePayload.TYPE);
        } catch (RuntimeException e) {
            lastError = "channel query: " + e;
            return false;
        }
    }

    private static boolean worldRuntimeEnabled() {
        return CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME);
    }

    /** Diagnostic summary for logs/debug overlays. */
    public static String statusText() {
        return "levels=" + LEVEL_STATES.size()
                + " players=" + PLAYER_STATES.size()
                + " snapshots=" + sentSnapshots
                + " deltas=" + sentDeltas
                + " regions=" + sentRegions
                + " skippedPlayers=" + skippedPlayers
                + " lastError=" + (lastError.isEmpty() ? "none" : lastError);
    }

    /** Clears all state. Called on server stop and useful in tests. */
    public static void reset() {
        LEVEL_STATES.clear();
        PLAYER_STATES.clear();
        NEXT_SEQUENCE.set(0L);
        sentSnapshots = 0L;
        sentDeltas = 0L;
        sentRegions = 0L;
        skippedPlayers = 0L;
        lastError = "";
    }

    private static final class LevelState {
        private final Map<String, Double> animation = new HashMap<>();
    }

    private static final class PlayerState {
        private ResourceKey<Level> dimension;
        private Map<String, RegionTickState> lastSent;
        private long lastSentGameTime;
    }
}
