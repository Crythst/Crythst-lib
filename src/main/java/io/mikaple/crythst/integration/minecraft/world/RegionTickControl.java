package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionMicroPlan;
import io.mikaple.crythst.api.world.RegionTickSettings;

import java.util.Objects;

/**
 * Per-region tick controls modelled after the vanilla {@code /tick} command.
 *
 * <p>The state is transient runtime state, not saved data. It controls the
 * automatic region tick service and does not alter vanilla's global
 * {@code ServerTickRateManager}.</p>
 */
public final class RegionTickControl {
    /** Vanilla's default tick rate. */
    public static final float DEFAULT_RATE = 20.0F;
    /** Minimum accepted region tick rate. */
    public static final float MIN_RATE = 1.0F;
    /** Maximum accepted region tick rate. */
    public static final float MAX_RATE = 10_000.0F;

    private boolean frozen;
    private float rate = DEFAULT_RATE;
    private int sprintTicks;
    private int stepTicks;
    private boolean steppingThisTick;
    private boolean suspendedThisTick;
    private double rateAccumulator;
    private RegionMicroPlan microPlan;
    private long microCursor;
    private String lastMicroResult = "";
    private boolean visualize = true;

    public boolean frozen() {
        return frozen;
    }

    /** Freezes automatic region passes. */
    public void freeze() {
        frozen = true;
    }

    /** Resumes automatic region passes. */
    public void unfreeze() {
        frozen = false;
    }

    public float rate() {
        return rate;
    }

    /** Sets the region tick rate in ticks per second, clamped to vanilla's range. */
    public void rate(float value) {
        if (!Float.isFinite(value)) {
            throw new IllegalArgumentException("tick rate must be finite");
        }
        rate = Math.max(MIN_RATE, Math.min(MAX_RATE, value));
    }

    public int sprintTicks() {
        return sprintTicks;
    }

    /** Requests one region pass per server tick for {@code ticks} server ticks. */
    public void sprint(int ticks) {
        if (ticks < 1) {
            throw new IllegalArgumentException("sprint ticks must be at least 1");
        }
        sprintTicks = ticks;
    }

    public void stopSprint() {
        sprintTicks = 0;
    }

    /** Consumes one sprint tick; returns whether the tick was executed. */
    public boolean consumeSprint() {
        if (sprintTicks <= 0) {
            return false;
        }
        sprintTicks--;
        return true;
    }

    public int stepTicks() {
        return stepTicks;
    }

    /** Marks the current server tick as an explicit frozen step tick. */
    public void beginStepTick() {
        steppingThisTick = true;
    }

    /** Clears the explicit frozen step marker after the level tick. */
    public void endStepTick() {
        steppingThisTick = false;
    }

    public boolean steppingThisTick() {
        return steppingThisTick;
    }

    /**
     * Gate for a normal, unfrozen server tick. A rate of 20 lets every tick
     * through; lower rates suspend a deterministic fraction of ticks so the
     * entire region (not just random ticks) slows down. Rates above 20 still
     * run at most one full level tick per server tick.
     */
    public void beginRateTick() {
        suspendedThisTick = false;
        if (frozen() || sprintTicks > 0) {
            return;
        }
        rateAccumulator = Math.min(2.0, rateAccumulator + rate / DEFAULT_RATE);
        if (rateAccumulator + 1.0e-9 >= 1.0) {
            rateAccumulator -= 1.0;
            if (rateAccumulator < 0.0) {
                rateAccumulator = 0.0;
            }
        } else {
            suspendedThisTick = true;
        }
    }

    public boolean suspendedThisTick() {
        return suspendedThisTick;
    }

    public void endRateTick() {
        suspendedThisTick = false;
    }

    /** Requests {@code ticks} region passes while frozen. */
    public void step(int ticks) {
        if (ticks < 1) {
            throw new IllegalArgumentException("step ticks must be at least 1");
        }
        stepTicks = ticks;
    }

    public void stopStep() {
        stepTicks = 0;
    }

    /** Consumes one step tick; returns whether the tick was executed. */
    public boolean consumeStep() {
        if (stepTicks <= 0) {
            return false;
        }
        stepTicks--;
        return true;
    }

    /**
     * Converts the configured tick rate into a region-pass interval.
     *
     * <p>A rate of 20 leaves the base interval unchanged, 10 doubles it and 40
     * halves it. The result is capped at one pass per server tick; region
     * passes are deliberately not executed multiple times inside one server
     * tick.</p>
     */
    public int effectiveIntervalTicks(int baseIntervalTicks) {
        if (baseIntervalTicks < 1) {
            throw new IllegalArgumentException("base interval must be at least 1");
        }
        final double scaled = baseIntervalTicks * (double) DEFAULT_RATE / rate;
        return Math.max(1, (int) Math.round(scaled));
    }

    /** Applies the command-level expectation that a controlled region is active. */
    public static RegionTickSettings activeSettings(RegionTickSettings settings) {
        Objects.requireNonNull(settings, "settings");
        return settings.withAutoTick(true)
                .withRandomTicks(true)
                .withMaxChunksPerTick(Integer.MAX_VALUE);
    }

    /** Whether a micro-timing plan is currently active. */
    public boolean microEnabled() {
        return microPlan != null;
    }

    /** Active micro plan, or {@code null} when the region uses a normal pass. */
    public RegionMicroPlan microPlan() {
        return microPlan;
    }

    /** Enables micro-timing with the given plan. */
    public void enableMicro(RegionMicroPlan plan) {
        microPlan = Objects.requireNonNull(plan, "plan");
        lastMicroResult = "";
    }

    /** Disables micro-timing; the next normal pass resumes. */
    public void disableMicro() {
        microPlan = null;
        lastMicroResult = "";
    }

    /** Resets the micro-step cursor to zero without changing the plan. */
    public void resetMicro() {
        microCursor = 0L;
        lastMicroResult = "";
    }

    /** Summary of the last executed micro-step, or an empty string when none ran. */
    public String lastMicroResult() {
        return lastMicroResult;
    }

    /** Records the summary of the last executed micro-step. */
    public void lastMicroResult(String value) {
        lastMicroResult = value == null ? "" : value;
    }

    /** Absolute micro-step counter. */
    public long microCursor() {
        return microCursor;
    }

    /** Current micro-step, reduced modulo the plan cycle. */
    public int currentMicroStep() {
        final RegionMicroPlan plan = microPlan;
        return plan == null ? 0 : (int) Math.floorMod(microCursor, plan.subSteps());
    }

    /**
     * Returns the current micro-step and advances the cursor by one.
     *
     * @throws IllegalStateException when micro-timing is not enabled
     */
    public int takeMicroStep() {
        final RegionMicroPlan plan = microPlan;
        if (plan == null) {
            throw new IllegalStateException("micro-timing is not enabled");
        }
        final int step = (int) Math.floorMod(microCursor, plan.subSteps());
        microCursor++;
        return step;
    }

    /** Whether this region's entities are drawn as colored glass blocks. On by default. */
    public boolean visualize() {
        return visualize;
    }

    /** Enables or disables the colored glass-block entity overlay. */
    public void visualize(boolean value) {
        visualize = value;
    }

    /** One-line diagnostic for {@code /regiontick ... query}. */
    public String describe() {
        return "freeze=" + frozen
                + " rate=" + String.format(java.util.Locale.ROOT, "%.2f", rate)
                + " sprintTicks=" + sprintTicks
                + " stepTicks=" + stepTicks
                + " micro=" + (microPlan == null
                ? "off"
                : ("step=" + currentMicroStep() + " " + microPlan.describe()))
                + " lastMicro=" + (lastMicroResult.isEmpty() ? "none" : lastMicroResult)
                + " visualize=" + visualize;
    }
}
