package io.mikaple.crythst.client.subtick;

import io.mikaple.crythst.network.subtick.SubtickPayloads;

import java.util.List;

/**
 * Client mirror of the server's live subtick snapshot.
 */
public final class SubtickClientState {
    private static List<SubtickPayloads.Event> events = List.of();
    private static String region = "";
    private static boolean active;
    private static long update;
    private static long tick;
    private static boolean autoStep;
    private static int autoDelayMillis = 100;
    private static boolean autoStopOnBlockChange = true;
    private static boolean autoNextTick = true;
    private static int totalEvents;
    private static long revision;

    private static List<SubtickPayloads.ScheduledTickView> scheduledTicks = List.of();
    private static String scheduledRegion = "";
    private static long scheduledGameTime;
    private static long scheduledRevision;
    private static boolean showScheduled = true;

    private SubtickClientState() {
    }

    public static void apply(SubtickPayloads.StateS2C payload) {
        events = payload.events();
        region = payload.region();
        active = payload.active();
        update = payload.update();
        tick = payload.tick();
        autoStep = payload.autoStep();
        autoDelayMillis = payload.autoDelayMillis();
        autoStopOnBlockChange = payload.autoStopOnBlockChange();
        autoNextTick = payload.autoNextTick();
        totalEvents = payload.totalEvents();
        revision++;
    }

    public static void apply(SubtickPayloads.ScheduledTicksS2C payload) {
        scheduledTicks = payload.ticks();
        scheduledRegion = payload.region();
        scheduledGameTime = payload.gameTime();
        scheduledRevision++;
    }

    public static void reset() {
        events = List.of();
        region = "";
        active = false;
        update = 0L;
        tick = 0L;
        autoStep = false;
        autoDelayMillis = 100;
        autoStopOnBlockChange = true;
        autoNextTick = true;
        totalEvents = 0;
        scheduledTicks = List.of();
        scheduledRegion = "";
        scheduledGameTime = 0L;
        revision++;
        scheduledRevision++;
    }

    public static boolean toggleScheduled() {
        showScheduled = !showScheduled;
        return showScheduled;
    }

    public static void setShowScheduled(boolean value) {
        showScheduled = value;
    }

    public static List<SubtickPayloads.Event> events() {
        return events;
    }

    public static String region() {
        return region;
    }

    public static boolean active() {
        return active;
    }

    public static long update() {
        return update;
    }

    public static long tick() {
        return tick;
    }

    public static boolean autoStep() {
        return autoStep;
    }

    public static int autoDelayMillis() {
        return autoDelayMillis;
    }

    public static boolean autoStopOnBlockChange() {
        return autoStopOnBlockChange;
    }

    public static boolean autoNextTick() {
        return autoNextTick;
    }

    public static int totalEvents() {
        return totalEvents;
    }

    public static long revision() {
        return revision;
    }

    public static List<SubtickPayloads.ScheduledTickView> scheduledTicks() {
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
