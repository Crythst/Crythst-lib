package io.mikaple.crythst.integration.minecraft.world.subtick;

import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Live subtick state for one region.
 *
 * <p>There is intentionally no history or replay cursor: {@link #beginUpdate}
 * replaces the previous live event list with the work of the update that is
 * about to run, and hooks append events as the manager actually executes it.
 * The client always displays the current snapshot.</p>
 */
public final class SubtickSession {
    private final String regionName;
    private final boolean unfreezeOnStop;
    private RegionBounds bounds;
    private boolean active = true;
    private long update;
    private long gameTime;
    private int nextSequence;
    private long revision;
    private List<SubtickEvent> events = new ArrayList<>();
    private String lastSummary = "";
    public static final int DEFAULT_AUTO_DELAY_MILLIS = 100;
    private boolean autoStep;
    private int autoDelayMillis = DEFAULT_AUTO_DELAY_MILLIS;
    private boolean autoStopOnBlockChange = true;
    private boolean autoNextTick = true;
    private long nextAutoStepNanos;

    public SubtickSession(String regionName, RegionBounds bounds, boolean unfreezeOnStop) {
        this.regionName = Objects.requireNonNull(regionName, "regionName");
        this.bounds = Objects.requireNonNull(bounds, "bounds");
        this.unfreezeOnStop = unfreezeOnStop;
    }

    public String regionName() {
        return regionName;
    }

    public boolean unfreezeOnStop() {
        return unfreezeOnStop;
    }

    public RegionBounds bounds() {
        return bounds;
    }

    public void bounds(RegionBounds bounds) {
        this.bounds = Objects.requireNonNull(bounds, "bounds");
    }

    public boolean active() {
        return active;
    }

    public void deactivate() {
        active = false;
        revision++;
    }

    public long update() {
        return update;
    }

    public long gameTime() {
        return gameTime;
    }

    public void gameTime(long value) {
        this.gameTime = value;
    }

    public long revision() {
        return revision;
    }

    public boolean autoStepEnabled() {
        return autoStep;
    }

    public int autoDelayMillis() {
        return autoDelayMillis;
    }

    public boolean autoStopOnBlockChange() {
        return autoStopOnBlockChange;
    }

    public boolean autoNextTick() {
        return autoNextTick;
    }

    public void setAutoNextTick(boolean enabled) {
        this.autoNextTick = enabled;
        this.revision++;
    }

    public void setAutoStep(boolean enabled) {
        this.autoStep = enabled;
        this.nextAutoStepNanos = enabled ? 0L : 0L;
        this.revision++;
    }

    public void setAutoDelayMillis(int millis) {
        this.autoDelayMillis = Math.max(1, millis);
        this.nextAutoStepNanos = 0L;
        this.revision++;
    }

    public void setAutoStopOnBlockChange(boolean stop) {
        this.autoStopOnBlockChange = stop;
        this.revision++;
    }

    /** Returns true when an automatic step is due and schedules the next one. */
    public boolean pollAutoStep(long nowNanos) {
        if (!active || !autoStep) {
            return false;
        }
        if (nextAutoStepNanos != 0L && nowNanos < nextAutoStepNanos) {
            return false;
        }
        nextAutoStepNanos = nowNanos + Math.max(1, autoDelayMillis) * 1_000_000L;
        return true;
    }

    public String lastSummary() {
        return lastSummary;
    }

    /** Begins a new controlled tick: advances the displayed tick and clears the old snapshot. */
    public void beginTick(long gameTime) {
        this.gameTime = gameTime;
        this.nextSequence = 0;
        this.events = new ArrayList<>();
        this.revision++;
    }

    /** Begins a fresh live snapshot for the next controlled update/tick. */
    public void beginUpdate(long gameTime) {
        this.gameTime = gameTime;
        this.update++;
        this.nextSequence = 0;
        this.events = new ArrayList<>();
        this.revision++;
    }

    /** Clears the currently displayed live events without stopping the session. */
    public void clearEvents() {
        this.nextSequence = 0;
        this.events = new ArrayList<>();
        this.lastSummary = "";
        this.revision++;
    }

    /** Records one event if it belongs to this region. */
    public boolean record(SubtickKind kind, BlockPos pos, BlockPos source, Object subject,
                          String phase, int depth, String detail) {
        if (!active || pos == null || !bounds.contains(pos)) {
            return false;
        }
        events.add(new SubtickEvent(gameTime, nextSequence++, kind, pos, source, subject,
                phase, depth, detail));
        revision++;
        return true;
    }

    public void lastSummary(String summary) {
        this.lastSummary = summary == null ? "" : summary;
    }

    /** Immutable snapshot of the current live step. */
    public List<SubtickEvent> events() {
        return List.copyOf(events);
    }

    public int eventCount() {
        return events.size();
    }
}
