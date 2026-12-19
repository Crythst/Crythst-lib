package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.RegionGlassMarker;
import io.mikaple.crythst.mixin.BlockDisplayInvoker;
import io.mikaple.crythst.mixin.DisplayInvoker;
import io.mikaple.crythst.network.region.RegionTickStatePayload;
import com.mojang.math.Transformation;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Spawns vanilla-visible stained-glass marker entities for visualized regions.
 *
 * <p>Vanilla clients cannot render Crythst's gizmo overlay, so the server
 * maintains one {@link Display.BlockDisplay} per visualized entity, carrying a
 * stained-glass block in the same UUID-derived color the Crythst client uses.
 * The display is a normal entity, so it reaches vanilla clients through the
 * regular entity packets.</p>
 *
 * <p>Markers are only spawned while at least one player in the level cannot
 * receive the region tick payload (that is, a client without Crythst). Crythst
 * clients hide the marker entity locally and draw their own overlay, avoiding
 * double rendering. Clearing the region's {@code visualize} flag removes the
 * markers on the next server tick.</p>
 *
 * <p>Markers carry a reserved hidden custom name. A stale marker left by a
 * crash or a previous world session is discarded when its entity loads, so the
 * transient {@code visualize} flag cannot leave permanent entities behind.</p>
 */
public final class RegionGlassMarkerService {
    /** Hard cap on live marker entities per level. */
    public static final int MAX_MARKERS_PER_LEVEL = 1024;

    private static final Transformation CENTERED_BLOCK = new Transformation(
            new Vector3f(-0.5F, -0.5F, -0.5F), new Quaternionf(),
            new Vector3f(1.0F), new Quaternionf());
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final Map<ServerLevel, LevelState> LEVELS = new IdentityHashMap<>();

    private RegionGlassMarkerService() {
    }

    /** Idempotent lifecycle registration. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerTickEvents.END_LEVEL_TICK.register(RegionGlassMarkerService::tick);
        ServerEntityEvents.ENTITY_LOAD.register(RegionGlassMarkerService::onEntityLoad);
        ServerLevelEvents.UNLOAD.register((server, level) -> clear(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
        Crythst.LOGGER.info("Crythst region glass marker service registered");
    }

    private static void tick(ServerLevel level) {
        // Keep the state even when nothing is visualized so the one-time stale
        // cleanup is not repeated every tick.
        final LevelState state = LEVELS.computeIfAbsent(level, ignored -> new LevelState());
        if (!state.cleaned) {
            cleanupStale(level, state);
            state.cleaned = true;
        }

        if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)
                || !needsVanillaMarkers(level)) {
            clearMarkers(state);
            return;
        }
        final WorldRuntime runtime = WorldRuntime.get(level);
        final List<WorldRegion> visualized = new ArrayList<>();
        for (WorldRegion region : runtime.regions()) {
            final RegionTickControl control = runtime.tickControl(region.name());
            // Entity glass markers are a frozen-region inspection tool. Once
            // a region is unfrozen (or disabled), remove its marker entities.
            if (region.enabled() && control.frozen() && control.visualize()) {
                visualized.add(region);
            }
        }
        if (visualized.isEmpty()) {
            clearMarkers(state);
            return;
        }

        final Map<UUID, Desired> desired = new HashMap<>();
        final List<Entity> entities = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            entities.add(entity);
        }
        for (Entity entity : entities) {
            if (desired.size() >= MAX_MARKERS_PER_LEVEL) {
                break;
            }
            if (!isCandidate(entity)) {
                continue;
            }
            for (WorldRegion region : visualized) {
                if (region.bounds().contains(entity.blockPosition())) {
                    desired.put(entity.getUUID(),
                            new Desired(entity, RegionGlassMarker.color(entity.getUUID())));
                    break;
                }
            }
        }

        // Drop markers whose source entity left, died, or is no longer in a
        // visualized region.
        state.markers.entrySet().removeIf(entry -> {
            final Marker marker = entry.getValue();
            if (desired.containsKey(entry.getKey()) && !marker.entity.isRemoved()) {
                return false;
            }
            if (!marker.entity.isRemoved()) {
                marker.entity.discard();
            }
            state.markerIds.remove(marker.entity.getUUID());
            return true;
        });

        for (Map.Entry<UUID, Desired> entry : desired.entrySet()) {
            final Marker existing = state.markers.get(entry.getKey());
            if (existing != null) {
                if (!existing.entity.isRemoved()) {
                    position(existing.entity, entry.getValue().source());
                    continue;
                }
                state.markers.remove(entry.getKey());
                state.markerIds.remove(existing.entity.getUUID());
            }
            final Marker created = spawn(level, state, entry.getValue());
            if (created != null) {
                state.markers.put(entry.getKey(), created);
            }
        }
    }

    private static void onEntityLoad(Entity entity, ServerLevel level) {
        if (!RegionGlassMarker.isMarker(entity)) {
            return;
        }
        final LevelState state = LEVELS.get(level);
        if (state == null || !state.markerIds.contains(entity.getUUID())) {
            entity.discard();
        }
    }

    private static boolean isCandidate(Entity entity) {
        return !entity.isRemoved()
                && !(entity instanceof Player)
                && !(entity instanceof Display)
                && !RegionGlassMarker.isMarker(entity);
    }

    private static Marker spawn(ServerLevel level, LevelState state, Desired desired) {
        final Display.BlockDisplay display = EntityTypes.BLOCK_DISPLAY.create(
                level, EntitySpawnReason.COMMAND);
        if (display == null) {
            return null;
        }
        ((BlockDisplayInvoker) (Object) display).crythst$setBlockState(
                Blocks.STAINED_GLASS.pick(desired.color()).defaultBlockState());
        ((DisplayInvoker) (Object) display).crythst$setTransformation(CENTERED_BLOCK);
        position(display, desired.source());
        display.setNoGravity(true);
        display.setSilent(true);
        RegionGlassMarker.tag(display);
        // Register before adding: ENTITY_LOAD fires synchronously and would
        // otherwise discard our own marker as stale.
        state.markerIds.add(display.getUUID());
        if (!level.addFreshEntity(display)) {
            state.markerIds.remove(display.getUUID());
            return null;
        }
        return new Marker(display);
    }

    private static void position(Display.BlockDisplay display, Entity source) {
        final Vec3 center = source.getBoundingBox().getCenter();
        display.setPos(center.x, center.y, center.z);
    }

    private static boolean needsVanillaMarkers(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (!ServerPlayNetworking.canSend(player, RegionTickStatePayload.TYPE)) {
                return true;
            }
        }
        return false;
    }

    private static void cleanupStale(ServerLevel level, LevelState state) {
        final List<Entity> stale = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (RegionGlassMarker.isMarker(entity)
                    && !state.markerIds.contains(entity.getUUID())) {
                stale.add(entity);
            }
        }
        for (Entity entity : stale) {
            entity.discard();
        }
    }

    private static void clearMarkers(LevelState state) {
        for (Marker marker : state.markers.values()) {
            if (!marker.entity.isRemoved()) {
                marker.entity.discard();
            }
        }
        state.markers.clear();
        state.markerIds.clear();
    }

    /** Removes all glass marker entities and state for a level. */
    public static void clear(ServerLevel level) {
        if (level == null) {
            return;
        }
        final LevelState state = LEVELS.remove(level);
        if (state != null) {
            clearMarkers(state);
        }
    }

    private static void clearAll() {
        for (ServerLevel level : List.copyOf(LEVELS.keySet())) {
            clear(level);
        }
    }

    private record Desired(Entity source, net.minecraft.world.item.DyeColor color) {
    }

    private record Marker(Display.BlockDisplay entity) {
    }

    private static final class LevelState {
        private final Map<UUID, Marker> markers = new HashMap<>();
        private final Set<UUID> markerIds = new HashSet<>();
        private boolean cleaned;
    }
}
