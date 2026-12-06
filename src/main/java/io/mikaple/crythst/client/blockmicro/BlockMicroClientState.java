package io.mikaple.crythst.client.blockmicro;

import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;

import java.util.List;

/**
 * Client mirror of the server's block-micro timeline. Everything here is
 * replace-by-snapshot state; the server remains authoritative for the cursor.
 */
public final class BlockMicroClientState {
    private static List<BlockMicroPayloads.Row> rows = List.of();
    private static int cursor = -1;
    private static int totalRows;
    private static boolean recording;
    private static String region = "";
    private static long revision;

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

    public static void reset() {
        rows = List.of();
        cursor = -1;
        totalRows = 0;
        recording = false;
        region = "";
        revision++;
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
}
