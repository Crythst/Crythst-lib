package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickControl;
import io.mikaple.crythst.integration.minecraft.world.RegionTickService;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import io.mikaple.crythst.network.region.RegionMicroStepPayload.RegionMicroStepC2S;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.commands.Commands;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Server receiver for {@link RegionMicroStepC2S}.
 *
 * <p>Only gamemasters may ask a region to advance. The request is executed on
 * the server thread and only when the region is enabled, micro-timing is on and
 * the region is frozen; a normal region must not be driven twice. Every
 * accepted request refreshes the client-visible tick state so all watchers see
 * the new micro-step and its result.</p>
 */
public final class RegionMicroServerNetworking {
    /** Matches {@code /regiontick ... micro step} and the block-micro bound. */
    public static final int MAX_STEPS_PER_REQUEST = 256;

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private RegionMicroServerNetworking() {
    }

    /** Idempotent payload registration. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerPlayNetworking.registerGlobalReceiver(RegionMicroStepC2S.TYPE,
                (payload, context) -> {
                    final ServerPlayer player = context.player();
                    final MinecraftServer server = player.level().getServer();
                    if (server == null) {
                        return;
                    }
                    server.execute(() -> step(player, payload));
                });
    }

    private static void step(ServerPlayer player, RegionMicroStepC2S payload) {
        if (!allowed(player)) {
            return;
        }
        final ServerLevel level = player.level();
        final WorldRuntime runtime = WorldRuntime.get(level);
        final WorldRegion region = runtime.region(payload.region()).orElse(null);
        if (region == null || !region.enabled()) {
            return;
        }
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.microEnabled() || !control.frozen()) {
            return;
        }
        final int count = Math.max(1, Math.min(MAX_STEPS_PER_REQUEST, payload.count()));
        try {
            for (int i = 0; i < count; i++) {
                RegionTickService.microStepNow(runtime, region);
            }
        } catch (RuntimeException error) {
            Crythst.LOGGER.warn("Could not micro-step region {} for {}",
                    region.name(), player.getUUID(), error);
            return;
        }
        RegionTickSync.notifyChanged(level);
    }

    private static boolean allowed(ServerPlayer player) {
        return player.createCommandSourceStack().permissions()
                .hasPermission(net.minecraft.server.permissions.Permissions.COMMANDS_GAMEMASTER);
    }
}
