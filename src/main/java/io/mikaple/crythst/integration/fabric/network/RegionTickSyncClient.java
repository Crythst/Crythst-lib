package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.client.region.ClientRegionTickCache;
import io.mikaple.crythst.network.region.RegionTickStatePayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.Identifier;

/**
 * Client receivers for region tick state.
 *
 * <p>Packets are applied on the client thread. The cache is cleared on
 * disconnect and as soon as the displayed dimension changes; the server also
 * sends a fresh full snapshot when it observes a dimension change.</p>
 */
@Environment(EnvType.CLIENT)
final class RegionTickSyncClient {
    private RegionTickSyncClient() {
    }

    static void register() {
        ClientPlayNetworking.registerGlobalReceiver(RegionTickStatePayload.TYPE,
                (payload, context) -> context.client().execute(
                        () -> apply(context.client(), payload)));

        ClientPlayConnectionEvents.DISCONNECT.register((listener, client) ->
                ClientRegionTickCache.INSTANCE.clear());

        ClientTickEvents.END_CLIENT_TICK.register(RegionTickSyncClient::tickDimension);
    }

    private static void apply(Minecraft client, RegionTickStatePayload payload) {
        if (client.level == null) {
            ClientRegionTickCache.INSTANCE.clear();
            return;
        }
        ClientRegionTickCache.INSTANCE.apply(payload, client.level.getGameTime(),
                client.level.dimension().identifier());
    }

    private static void tickDimension(Minecraft client) {
        final ClientRegionTickCache cache = ClientRegionTickCache.INSTANCE;
        if (client.level == null) {
            if (cache.activeDimension() != null) {
                cache.clear();
            }
            return;
        }
        final Identifier active = cache.activeDimension();
        if (active != null && !active.equals(client.level.dimension().identifier())) {
            cache.clear();
        }
    }
}
