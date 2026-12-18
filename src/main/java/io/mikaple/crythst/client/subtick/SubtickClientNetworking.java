package io.mikaple.crythst.client.subtick;

import io.mikaple.crythst.network.subtick.SubtickPayloads;
import io.mikaple.crythst.network.subtick.SubtickProtocol;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client receivers and intent senders for live subticks.
 */
@Environment(EnvType.CLIENT)
public final class SubtickClientNetworking {
    private SubtickClientNetworking() {
    }

    public static void register() {
        SubtickProtocol.register();
        ClientPlayNetworking.registerGlobalReceiver(SubtickPayloads.StateS2C.TYPE,
                (payload, context) -> context.client().execute(
                        () -> SubtickClientState.apply(payload)));
        ClientPlayNetworking.registerGlobalReceiver(SubtickPayloads.ScheduledTicksS2C.TYPE,
                (payload, context) -> context.client().execute(
                        () -> SubtickClientState.apply(payload)));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> request());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                SubtickClientState.reset());
    }

    /** Asks the server for a fresh live snapshot. */
    public static void request() {
        send(SubtickPayloads.RequestC2S.INSTANCE);
    }

    /** Asks the server manager to execute {@code count} controlled ticks immediately. */
    public static void step(String region, int count) {
        if (count <= 0) {
            return;
        }
        send(new SubtickPayloads.StepC2S(region == null ? "" : region, count));
    }

    private static void send(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        }
    }
}
