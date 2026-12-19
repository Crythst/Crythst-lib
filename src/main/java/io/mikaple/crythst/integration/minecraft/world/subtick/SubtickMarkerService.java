package io.mikaple.crythst.integration.minecraft.world.subtick;

import com.mojang.math.Transformation;
import io.mikaple.crythst.mixin.BlockDisplayInvoker;
import io.mikaple.crythst.mixin.DisplayInvoker;
import io.mikaple.crythst.mixin.TextDisplayInvoker;
import io.mikaple.crythst.network.subtick.SubtickPayloads;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Blocks;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server-spawned stained-glass shells plus text labels for vanilla clients.
 *
 * <p>Markers mirror the live subtick snapshot: {@link #showLatest} replaces
 * the previous markers with the events produced by the most recent controlled
 * tick/step. Each label shows sequence, update kind, phase and detail so
 * vanilla clients receive the same information as Crythst's gizmo overlay.</p>
 */
public final class SubtickMarkerService {
    /** Hidden custom name identifying a subtick shell entity. */
    public static final String CUSTOM_NAME = "crythst:subtick";
    /** Hidden custom name identifying a subtick text label. */
    public static final String LABEL_NAME = "crythst:subtick_label";
    /** Legacy marker names left behind by earlier micro/blockmicro builds. */
    private static final String LEGACY_CUSTOM_NAME = "crythst:block_micro";
    private static final String LEGACY_LABEL_NAME = "crythst:block_micro_label";
    /** How many events from the latest live step keep a marker. */
    public static final int MAX_MARKERS = 64;

    // BlockDisplay models span 0..1 from their entity origin, while the display
    // is positioned at the block centre. Translate by half a block (offset for
    // the 1.02 shell scale) so the shell wraps the exact block position.
    private static final Transformation SHELL = new Transformation(
            new Vector3f(-0.51F, -0.51F, -0.51F), new Quaternionf(),
            new Vector3f(1.02F), new Quaternionf());
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final Map<ServerLevel, Trail> LEVELS = new IdentityHashMap<>();
    private static final Set<ServerLevel> SCANNED_LEVELS =
            java.util.Collections.newSetFromMap(new IdentityHashMap<>());

    private SubtickMarkerService() {
    }

    /** Idempotent lifecycle registration; called from subtick lifecycle. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerEntityEvents.ENTITY_LOAD.register(SubtickMarkerService::onEntityLoad);
        ServerLevelEvents.UNLOAD.register((server, level) -> {
            SCANNED_LEVELS.remove(level);
            clear(level);
        });
        ServerLifecycleEvents.SERVER_STOPPING.register(server -> clearAll());
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
    }

    /** Replaces the marker trail with the current live event snapshot. */
    public static void showLatest(ServerLevel level, List<SubtickEvent> events) {
        clear(level);
        if (level == null) {
            return;
        }
        cleanupStaleOnce(level);
        if (events == null || events.isEmpty()) {
            return;
        }
        // Crythst clients render the same live snapshot with gizmos; only
        // spawn real display entities when at least one nearby client needs
        // vanilla-visible markers.
        if (!needsVanillaMarkers(level)) {
            return;
        }
        final int start = Math.max(0, events.size() - MAX_MARKERS);
        for (int i = start; i < events.size(); i++) {
            show(level, events.get(i));
        }
    }

    /** Spawns one shell and one label for a live event. */
    public static void show(ServerLevel level, SubtickEvent event) {
        final Display.BlockDisplay shell = spawnShell(level, event);
        if (shell == null) {
            return;
        }
        final Display.TextDisplay label = spawnLabel(level, event);
        final Trail trail = LEVELS.computeIfAbsent(level, ignored -> new Trail());

        add(level, trail, shell);
        if (label != null) {
            add(level, trail, label);
        }
        trail.markers.addLast(new Marker(shell, label));
    }

    private static Display.BlockDisplay spawnShell(ServerLevel level, SubtickEvent event) {
        final Display.BlockDisplay display = EntityTypes.BLOCK_DISPLAY.create(
                level, EntitySpawnReason.COMMAND);
        if (display == null) {
            return null;
        }
        final DyeColor color = DyeColor.byId(
                Math.floorMod(event.sequence(), DyeColor.VALUES.size()));
        ((BlockDisplayInvoker) (Object) display).crythst$setBlockState(
                Blocks.STAINED_GLASS.pick(color).defaultBlockState());
        ((DisplayInvoker) (Object) display).crythst$setTransformation(SHELL);
        display.setPos(event.pos().getX() + 0.5, event.pos().getY() + 0.5,
                event.pos().getZ() + 0.5);
        display.setNoGravity(true);
        display.setSilent(true);
        display.setCustomName(Component.literal(CUSTOM_NAME));
        display.setCustomNameVisible(false);
        return display;
    }

    private static Display.TextDisplay spawnLabel(ServerLevel level, SubtickEvent event) {
        final Display.TextDisplay label = EntityTypes.TEXT_DISPLAY.create(
                level, EntitySpawnReason.COMMAND);
        if (label == null) {
            return null;
        }
        ((TextDisplayInvoker) (Object) label).crythst$setText(
                Component.literal(labelText(event)));
        ((DisplayInvoker) (Object) label).crythst$setBillboardConstraints(
                Display.BillboardConstraints.CENTER);
        label.setPos(event.pos().getX() + 0.5, event.pos().getY() + 1.2,
                event.pos().getZ() + 0.5);
        label.setNoGravity(true);
        label.setSilent(true);
        label.setCustomName(Component.literal(LABEL_NAME));
        label.setCustomNameVisible(false);
        return label;
    }

    /** Compact type + phase + detail label shown above the shell. */
    public static String labelText(SubtickEvent event) {
        final StringBuilder text = new StringBuilder();
        text.append('#').append(event.sequence())
                .append(' ').append(event.kind().id())
                .append(" t").append(event.gameTime());
        if (event.phase() != null && !event.phase().isBlank()) {
            text.append(' ').append(event.phase());
        }
        if (event.detail() != null && !event.detail().isBlank()) {
            text.append(" | ").append(event.detail());
        }
        return text.toString();
    }

    private static void add(ServerLevel level, Trail trail, Entity entity) {
        trail.ids.add(entity.getUUID());
        if (!level.addFreshEntity(entity)) {
            trail.ids.remove(entity.getUUID());
            entity.discard();
        }
    }

    private static void discard(Trail trail, Entity entity) {
        if (entity == null) {
            return;
        }
        if (!entity.isRemoved()) {
            entity.discard();
        }
        trail.ids.remove(entity.getUUID());
    }

    /** Removes every marker for a level. */
    public static void clear(ServerLevel level) {
        if (level == null) {
            return;
        }
        final Trail trail = LEVELS.remove(level);
        if (trail != null) {
            for (Marker marker : trail.markers) {
                if (!marker.shell().isRemoved()) {
                    marker.shell().discard();
                }
                if (marker.label() != null && !marker.label().isRemoved()) {
                    marker.label().discard();
                }
            }
            trail.markers.clear();
            trail.ids.clear();
        }
    }

    /**
     * Removes both the tracked live trail and any untracked subtick marker
     * entities still present in the level. Used when a region unfreezes or a
     * subtick session stops.
     */
    public static void clearAll(ServerLevel level) {
        if (level == null) {
            return;
        }
        clear(level);
        cleanupStale(level, Set.of());
    }

    /** Discards marker entities that are not part of the tracked trail. */
    private static void cleanupStaleOnce(ServerLevel level) {
        if (!SCANNED_LEVELS.add(level)) {
            return;
        }
        final Trail trail = LEVELS.get(level);
        cleanupStale(level, trail == null ? Set.of() : trail.ids);
    }

    private static void cleanupStale(ServerLevel level, Set<UUID> liveIds) {
        final List<Entity> stale = new java.util.ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (!isMarker(entity) && !isLabel(entity)) {
                continue;
            }
            if (!liveIds.contains(entity.getUUID())) {
                stale.add(entity);
            }
        }
        for (Entity entity : stale) {
            if (!entity.isRemoved()) {
                entity.discard();
            }
        }
    }

    private static boolean needsVanillaMarkers(ServerLevel level) {
        for (ServerPlayer player : level.players()) {
            if (!ServerPlayNetworking.canSend(player, SubtickPayloads.StateS2C.TYPE)) {
                return true;
            }
        }
        return false;
    }

    /** Whether an entity is a subtick shell marker. */
    public static boolean isMarker(Entity entity) {
        if (!(entity instanceof Display.BlockDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        if (name == null) {
            return false;
        }
        final String value = name.getString();
        return CUSTOM_NAME.equals(value) || LEGACY_CUSTOM_NAME.equals(value);
    }

    /** Whether an entity is a subtick text label. */
    public static boolean isLabel(Entity entity) {
        if (!(entity instanceof Display.TextDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        if (name == null) {
            return false;
        }
        final String value = name.getString();
        return LABEL_NAME.equals(value) || LEGACY_LABEL_NAME.equals(value);
    }

    private static void onEntityLoad(Entity entity, ServerLevel level) {
        if (!isMarker(entity) && !isLabel(entity)) {
            return;
        }
        final Trail trail = LEVELS.get(level);
        if (trail == null || !trail.ids.contains(entity.getUUID())) {
            entity.discard();
        }
    }

    private static void clearAll() {
        for (ServerLevel level : List.copyOf(LEVELS.keySet())) {
            clear(level);
        }
        SCANNED_LEVELS.clear();
    }

    private record Marker(Display.BlockDisplay shell, Display.TextDisplay label) {
    }

    private static final class Trail {
        private final Deque<Marker> markers = new ArrayDeque<>();
        private final Set<UUID> ids = new HashSet<>();
    }
}
