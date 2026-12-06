package io.mikaple.crythst.network.blockmicro;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Registers the block-micro timeline payloads on both physical sides.
 *
 * <p>Registration is idempotent and must run before a client tries to send a
 * request or a server tries to answer one.</p>
 */
public final class BlockMicroProtocol {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private BlockMicroProtocol() {
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        PayloadTypeRegistry.clientboundPlay().register(
                BlockMicroPayloads.TimelineS2C.TYPE, BlockMicroPayloads.TimelineS2C.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                BlockMicroPayloads.CursorS2C.TYPE, BlockMicroPayloads.CursorS2C.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                BlockMicroPayloads.ScheduledTicksS2C.TYPE,
                BlockMicroPayloads.ScheduledTicksS2C.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                BlockMicroPayloads.RequestC2S.TYPE, BlockMicroPayloads.RequestC2S.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                BlockMicroPayloads.StepC2S.TYPE, BlockMicroPayloads.StepC2S.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                BlockMicroPayloads.JumpC2S.TYPE, BlockMicroPayloads.JumpC2S.CODEC);
    }
}
