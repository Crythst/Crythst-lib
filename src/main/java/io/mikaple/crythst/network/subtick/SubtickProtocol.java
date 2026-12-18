package io.mikaple.crythst.network.subtick;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Registers live subtick payloads on both physical sides.
 */
public final class SubtickProtocol {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private SubtickProtocol() {
    }

    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        PayloadTypeRegistry.clientboundPlay().register(
                SubtickPayloads.StateS2C.TYPE, SubtickPayloads.StateS2C.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(
                SubtickPayloads.ScheduledTicksS2C.TYPE,
                SubtickPayloads.ScheduledTicksS2C.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                SubtickPayloads.RequestC2S.TYPE, SubtickPayloads.RequestC2S.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(
                SubtickPayloads.StepC2S.TYPE, SubtickPayloads.StepC2S.CODEC);
    }
}
