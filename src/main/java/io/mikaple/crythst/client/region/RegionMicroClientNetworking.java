package io.mikaple.crythst.client.region;

import io.mikaple.crythst.network.region.RegionMicroStepPayload;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

/**
 * Client-side sender for region sub-tick micro-step requests.
 *
 * <p>The client only asks the server to advance a region's micro-step cursor;
 * the authoritative cursor comes back through the normal region tick-state
 * sync. Sends are silently skipped when the connected server does not
 * advertise the payload, so the keybind is harmless on vanilla servers.</p>
 */
@Environment(EnvType.CLIENT)
public final class RegionMicroClientNetworking {
    private RegionMicroClientNetworking() {
    }

    /**
     * Asks the server to advance {@code region} by {@code count} micro steps.
     * The server only implements forward stepping; non-positive counts are
     * ignored.
     */
    public static void step(String region, int count) {
        if (region == null || region.isBlank() || count <= 0) {
            return;
        }
        send(new RegionMicroStepPayload.RegionMicroStepC2S(region, count));
    }

    /** Sends a pre-built request when the server accepts this payload type. */
    public static void send(RegionMicroStepPayload.RegionMicroStepC2S payload) {
        if (payload == null) {
            return;
        }
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        }
    }
}
