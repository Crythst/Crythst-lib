package io.mikaple.crythst.client.blockmicro;

import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;

import java.util.List;

/**
 * Client mirror of the server's block-micro timeline. Everything here is
 * replace-by-snapshot state; the server remains authoritative for the cursor.
 *
 * <p>Scheduled ticks are a separate, loosely-coupled snapshot: the server
 * periodically pushes the next pending ticks for the recorded region so the
 * client can draw where work will run before it actually runs.</p>
 */
public final class BlockMicroClientState {
    private static List<BlockMicroPayloads.Row> rows = List.of();
    private static int cursor = -1;
    private static int totalRows;
    private static boolean recording;
    private static String region = "";
    private static long revision;

    private static List<BlockMicroPayloads.ScheduledTickView> scheduledTicks = List.of();
    private static String scheduledRegion = "";
    private static long scheduledGameTime;
    private static long scheduledRevision;
    private static boolean showScheduled = true;

    private BlockMicroClientState() {
    }

    public static void apply(BlockMicroPayloads.TimelineS2C payload) {
        rows = payload.rows();
        cursor = payload.cursor();
        totalRows = payload.totalRows();
        recording = payload.recording();
        region = payload.region();
        revision++;
    }

    public static void apply(BlockMicroPayloads.CursorS2C payload) {
        cursor = payload.cursor();
        totalRows = payload.totalRows();
        recording = payload.recording();
        region = payload.region();
        revision++;
    }

    public static void apply(BlockMicroPayloads.ScheduledTicksS2C payload) {
        scheduledTicks = payload.ticks();
        scheduledRegion = payload.region();
        scheduledGameTime = payload.gameTime();
        scheduledRevision++;
    }

    public static void reset() {
        rows = List.of();
        cursor = -1;
        totalRows = 0;
        recording = false;
        region = "";
        scheduledTicks = List.of();
        scheduledRegion = "";
        scheduledGameTime = 0L;
        revision++;
        scheduledRevision++;
    }

    /** Flips the scheduled-tick overlay; returns the new visibility. */
    public static boolean toggleScheduled() {
        showScheduled = !showScheduled;
        return showScheduled;
    }

    public static void setShowScheduled(boolean value) {
        showScheduled = value;
    }

    public static List<BlockMicroPayloads.Row> rows() {
        return rows;
    }

    public static int cursor() {
        return cursor;
    }

    public static int totalRows() {
        return totalRows;
    }

    public static boolean recording() {
        return recording;
    }

    public static String region() {
        return region;
    }

    public static long revision() {
        return revision;
    }

    public static List<BlockMicroPayloads.ScheduledTickView> scheduledTicks() {
        return scheduledTicks;
    }

    public static String scheduledRegion() {
        return scheduledRegion;
    }

    public static long scheduledGameTime() {
        return scheduledGameTime;
    }

    public static long scheduledRevision() {
        return scheduledRevision;
    }

    public static boolean showScheduled() {
        return showScheduled;
    }
}
