package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import com.mojang.math.Transformation;
import io.mikaple.crythst.mixin.BlockDisplayInvoker;
import io.mikaple.crythst.mixin.DisplayInvoker;
import io.mikaple.crythst.mixin.TextDisplayInvoker;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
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
 * Server-spawned stained-glass shells plus text labels that visualise block-micro
 * steps for vanilla clients.
 *
 * <p>Each stepped event spawns a {@link Display.BlockDisplay} at the updated
 * block, scaled slightly larger than one block so it encloses the real block.
 * A {@link Display.TextDisplay} above it shows the update type and sequence.
 * The colour comes from the event's sequence inside its tick, making the order
 * visible even when two steps touch different blocks that look identical
 * afterwards.</p>
 *
 * <p>Markers use distinct hidden custom names. Crythst clients suppress both
 * entities and draw the same information with a gizmo overlay instead.</p>
 */
public final class BlockMicroMarkerService {
    /** Hidden custom name identifying a block-micro shell entity. */
    public static final String CUSTOM_NAME = "crythst:block_micro";
    /** Hidden custom name identifying a block-micro text label. */
    public static final String LABEL_NAME = "crythst:block_micro_label";
    /** How many recent step markers stay in the world. */
    public static final int MAX_TRAIL = 32;

    private static final Transformation SHELL = new Transformation(
            new Vector3f(), new Quaternionf(), new Vector3f(1.02F), new Quaternionf());
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final Map<ServerLevel, Trail> LEVELS = new IdentityHashMap<>();

    private BlockMicroMarkerService() {
    }

    /** Idempotent lifecycle registration; called by the recorder. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerEntityEvents.ENTITY_LOAD.register(BlockMicroMarkerService::onEntityLoad);
        ServerLevelEvents.UNLOAD.register((server, level) -> clear(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
    }

    /** Spawns one shell and one label for a stepped event. */
    public static void show(ServerLevel level, BlockUpdateEvent event) {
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
        while (trail.markers.size() > MAX_TRAIL) {
            final Marker old = trail.markers.removeFirst();
            discard(trail, old.shell());
            discard(trail, old.label());
        }
    }

    private static Display.BlockDisplay spawnShell(ServerLevel level, BlockUpdateEvent event) {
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

    private static Display.TextDisplay spawnLabel(ServerLevel level, BlockUpdateEvent event) {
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

    /** Compact type + order label shown above the shell. */
    public static String labelText(BlockUpdateEvent event) {
        return "#" + event.sequence() + " " + event.kind().id() + " t" + event.gameTime();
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
        final Trail trail = LEVELS.remove(level);
        if (trail == null) {
            return;
        }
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

    /** Whether an entity is a block-micro shell marker. */
    public static boolean isMarker(Entity entity) {
        if (!(entity instanceof Display.BlockDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        return name != null && CUSTOM_NAME.equals(name.getString());
    }

    /** Whether an entity is a block-micro text label. */
    public static boolean isLabel(Entity entity) {
        if (!(entity instanceof Display.TextDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        return name != null && LABEL_NAME.equals(name.getString());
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
    }

    private record Marker(Display.BlockDisplay shell, Display.TextDisplay label) {
    }

    private static final class Trail {
        private final Deque<Marker> markers = new ArrayDeque<>();
        private final Set<UUID> ids = new HashSet<>();
    }
}
