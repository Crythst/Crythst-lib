package io.mikaple.crythst.client.blockmicro;

import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;
import io.mikaple.crythst.network.blockmicro.BlockMicroProtocol;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Client receivers and intent senders for the block-micro timeline.
 */
@Environment(EnvType.CLIENT)
public final class BlockMicroClientNetworking {
    private BlockMicroClientNetworking() {
    }

    public static void register() {
        BlockMicroProtocol.register();
        ClientPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.TimelineS2C.TYPE,
                (payload, context) -> context.client().execute(
                        () -> BlockMicroClientState.apply(payload)));
        ClientPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.CursorS2C.TYPE,
                (payload, context) -> context.client().execute(
                        () -> BlockMicroClientState.apply(payload)));
        ClientPlayNetworking.registerGlobalReceiver(BlockMicroPayloads.ScheduledTicksS2C.TYPE,
                (payload, context) -> context.client().execute(
                        () -> BlockMicroClientState.apply(payload)));
        ClientPlayConnectionEvents.JOIN.register((handler, sender, client) -> request());
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) ->
                BlockMicroClientState.reset());
    }

    /** Asks the server for a full snapshot. */
    public static void request() {
        send(BlockMicroPayloads.RequestC2S.INSTANCE);
    }

    /** Moves the server cursor by {@code delta} rows. */
    public static void step(int delta) {
        send(new BlockMicroPayloads.StepC2S(delta));
    }

    /** Jumps the server cursor to an absolute row. */
    public static void jump(int row) {
        send(new BlockMicroPayloads.JumpC2S(row));
    }

    private static void send(CustomPacketPayload payload) {
        if (ClientPlayNetworking.canSend(payload.type())) {
            ClientPlayNetworking.send(payload);
        }
    }
}
