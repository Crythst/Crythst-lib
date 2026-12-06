package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import com.mojang.math.Transformation;
import io.mikaple.crythst.mixin.BlockDisplayInvoker;
import io.mikaple.crythst.mixin.DisplayInvoker;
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
 * Server-spawned stained-glass shells that visualise block-micro steps.
 *
 * <p>Each stepped event spawns a {@link Display.BlockDisplay} at the updated
 * block, scaled slightly larger than one block so it encloses the real block.
 * The colour comes from the event's sequence inside its tick, making the order
 * visible even when two steps touch different blocks that look identical
 * afterwards.</p>
 *
 * <p>Markers use a distinct hidden custom name, so the Crythst client entity
 * overlay only suppresses region-entity markers, not these block-update
 * markers. They are visible to vanilla and modded clients alike.</p>
 */
public final class BlockMicroMarkerService {
    /** Hidden custom name identifying a block-micro marker entity. */
    public static final String CUSTOM_NAME = "crythst:block_micro";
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

    /** Spawns or keeps one marker for a stepped event. */
    public static void show(ServerLevel level, BlockUpdateEvent event) {
        final Display.BlockDisplay display = EntityTypes.BLOCK_DISPLAY.create(
                level, EntitySpawnReason.COMMAND);
        if (display == null) {
            return;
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

        final Trail trail = LEVELS.computeIfAbsent(level, ignored -> new Trail());
        trail.ids.add(display.getUUID());
        if (!level.addFreshEntity(display)) {
            trail.ids.remove(display.getUUID());
            return;
        }
        trail.markers.addLast(display);
        while (trail.markers.size() > MAX_TRAIL) {
            final Display.BlockDisplay old = trail.markers.removeFirst();
            if (!old.isRemoved()) {
                old.discard();
            }
            trail.ids.remove(old.getUUID());
        }
    }

    /** Removes every marker for a level. */
    public static void clear(ServerLevel level) {
        final Trail trail = LEVELS.remove(level);
        if (trail == null) {
            return;
        }
        for (Display.BlockDisplay marker : trail.markers) {
            if (!marker.isRemoved()) {
                marker.discard();
            }
        }
        trail.markers.clear();
        trail.ids.clear();
    }

    /** Whether an entity is a block-micro marker. */
    public static boolean isMarker(Entity entity) {
        if (!(entity instanceof Display.BlockDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        return name != null && CUSTOM_NAME.equals(name.getString());
    }

    private static void onEntityLoad(Entity entity, ServerLevel level) {
        if (!isMarker(entity)) {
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

    private static final class Trail {
        private final Deque<Display.BlockDisplay> markers = new ArrayDeque<>();
        private final Set<UUID> ids = new HashSet<>();
    }
}
