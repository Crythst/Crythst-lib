package io.mikaple.crythst.integration.fabric.network;

import io.mikaple.crythst.network.region.RegionTickSyncProtocol;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.server.level.ServerLevel;

/**
 * Entry point for region tick-state synchronisation.
 *
 * <p>Call {@link #registerCommon()} from the common initializer and
 * {@link #registerClient()} from the client initializer. This mirrors the
 * structure-sync split so dedicated servers never load client networking
 * classes.</p>
 */
public final class RegionTickSync {
    private RegionTickSync() {
    }

    /** Registers payload codecs and the server broadcaster. */
    public static void registerCommon() {
        RegionTickSyncProtocol.registerPayloads();
        RegionTickSyncServer.register();
    }

    /** Registers client receivers, cache reset and dimension tracking. */
    @Environment(EnvType.CLIENT)
    public static void registerClient() {
        RegionTickSyncProtocol.registerPayloads();
        RegionTickSyncClient.register();
    }

    /**
     * Notifies the broadcaster that a command changed region tick state. The
     * next server tick would also detect this; sending immediately keeps the
     * client's prediction anchor as close to the command as possible.
     */
    public static void notifyChanged(ServerLevel level) {
        RegionTickSyncServer.broadcastNow(level);
    }
}
