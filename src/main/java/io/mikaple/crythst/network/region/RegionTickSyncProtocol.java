package io.mikaple.crythst.network.region;

import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wire constants and payload registration for region tick-state synchronisation.
 *
 * <p>The protocol is intentionally small and defensive. A future incompatible
 * change increments {@link #VERSION}; clients reject payloads whose version they
 * do not understand instead of interpreting the bytes as a newer layout.</p>
 */
public final class RegionTickSyncProtocol {
    /** Current wire version. */
    public static final int VERSION = 3;
    /** Hard cap on regions in one payload. */
    public static final int MAX_REGIONS_PER_PAYLOAD = 4096;
    /** Matches {@code WorldRegion.MAX_NAME_LENGTH}. */
    public static final int MAX_REGION_NAME_LENGTH = 64;
    /** Same bound as {@code RegionMicroPlan.MAX_SUBSTEPS}; also caps phase lists. */
    public static final int MAX_MICRO_PHASES = 64;
    /** Maximum length of one micro phase id in the order/due lists. */
    public static final int MAX_MICRO_STRING_LENGTH = 64;
    /** Maximum length of the human-readable last micro-step summary. */
    public static final int MAX_MICRO_RESULT_LENGTH = 512;
    /** Minecraft's practical horizontal world limit, used as a sanity bound. */
    public static final int MAX_COORDINATE = 30_000_000;
    /** Same bound as {@code /regiontick sprint}. */
    public static final int MAX_SPRINT_TICKS = 1_000_000;
    /** Same bound as {@code /regiontick step}. */
    public static final int MAX_STEP_TICKS = 1_000_000;
    /** Server-side maximum accepted rate. */
    public static final float MAX_RATE = 10_000.0F;
    /** Sanity bound for the animation anchor. */
    public static final double MAX_ANIMATION_TICKS = 1.0e18;

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private RegionTickSyncProtocol() {
    }

    /** Idempotent registration on both physical sides. */
    public static void registerPayloads() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        PayloadTypeRegistry.clientboundPlay()
                .register(RegionTickStatePayload.TYPE, RegionTickStatePayload.STREAM_CODEC);
        PayloadTypeRegistry.serverboundPlay()
                .register(RegionMicroStepPayload.RegionMicroStepC2S.TYPE,
                        RegionMicroStepPayload.RegionMicroStepC2S.STREAM_CODEC);
    }
}
