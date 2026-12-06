package io.mikaple.crythst.api.world;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Immutable micro-timing plan for one region.
 *
 * <p>A normal region pass executes every enabled phase in vanilla order. A
 * micro plan instead maps each {@link RegionTickPhase} to a <em>sub-tick
 * offset</em> inside a repeating cycle of {@link #subSteps()} steps. Each
 * server tick (or each explicit {@code /regiontick ... micro step}) advances
 * the cycle by one step and runs only the phases whose offset matches that
 * step. This gives deterministic sub-tick control over ordering without
 * changing vanilla's global tick loop.</p>
 *
 * <p>Example: with {@code subSteps=4}, {@code entity=0},
 * {@code block_entity=1}, {@code random=2}, step 0 ticks entities, step 1 ticks
 * block entities, step 2 random-ticks chunks, and step 3 is idle.</p>
 *
 * <p>The plan is transient runtime state; it is not written to the region
 * store. Instances are immutable and safe to share between threads.</p>
 */
public final class RegionMicroPlan {
    /** Largest accepted sub-step cycle. */
    public static final int MAX_SUBSTEPS = 64;

    private final List<RegionTickPhase> order;
    private final Map<RegionTickPhase, Integer> offsets;
    private final int subSteps;

    /**
     * Creates a plan.
     *
     * @param order    phase execution order; must be non-empty and duplicate-free
     * @param subSteps cycle length in micro-steps, 1..{@link #MAX_SUBSTEPS}
     * @param offsets  optional per-phase offsets; missing phases default to 0
     */
    public RegionMicroPlan(List<RegionTickPhase> order, int subSteps,
                           Map<RegionTickPhase, Integer> offsets) {
        Objects.requireNonNull(order, "order");
        if (order.isEmpty()) {
            throw new IllegalArgumentException("micro plan order must not be empty");
        }
        if (subSteps < 1 || subSteps > MAX_SUBSTEPS) {
            throw new IllegalArgumentException(
                    "subSteps must be between 1 and " + MAX_SUBSTEPS + ": " + subSteps);
        }
        final Set<RegionTickPhase> seen = new LinkedHashSet<>();
        for (RegionTickPhase phase : order) {
            if (phase == null) {
                throw new IllegalArgumentException("phase must not be null");
            }
            if (!seen.add(phase)) {
                throw new IllegalArgumentException("duplicate phase in micro plan: " + phase.id());
            }
        }
        this.order = List.copyOf(order);
        this.subSteps = subSteps;

        final Map<RegionTickPhase, Integer> canonical = new EnumMap<>(RegionTickPhase.class);
        for (RegionTickPhase phase : this.order) {
            canonical.put(phase, 0);
        }
        if (offsets != null) {
            for (Map.Entry<RegionTickPhase, Integer> entry : offsets.entrySet()) {
                final RegionTickPhase phase = entry.getKey();
                if (phase == null || !seen.contains(phase)) {
                    continue;
                }
                final int value = Objects.requireNonNull(entry.getValue(), "offset");
                if (value < 0 || value >= subSteps) {
                    throw new IllegalArgumentException("offset for " + phase.id()
                            + " must be between 0 and " + (subSteps - 1) + ": " + value);
                }
                canonical.put(phase, value);
            }
        }
        this.offsets = Collections.unmodifiableMap(canonical);
    }

    /** Default plan: entity, block-entity and random ticks on separate sub-steps. */
    public static RegionMicroPlan defaults() {
        final Map<RegionTickPhase, Integer> offsets = new EnumMap<>(RegionTickPhase.class);
        offsets.put(RegionTickPhase.ENTITY, 0);
        offsets.put(RegionTickPhase.BLOCK_ENTITY, 1);
        offsets.put(RegionTickPhase.RANDOM, 2);
        return new RegionMicroPlan(
                List.of(RegionTickPhase.ENTITY, RegionTickPhase.BLOCK_ENTITY,
                        RegionTickPhase.RANDOM),
                4, offsets);
    }

    /** Phase execution order. */
    public List<RegionTickPhase> order() {
        return order;
    }

    /** Cycle length in micro-steps. */
    public int subSteps() {
        return subSteps;
    }

    /** Sub-tick offset of a phase, or 0 when the phase is not in the plan. */
    public int offset(RegionTickPhase phase) {
        final Integer value = offsets.get(phase);
        return value == null ? 0 : value;
    }

    /** Whether the phase participates in this plan at all. */
    public boolean contains(RegionTickPhase phase) {
        return offsets.containsKey(phase);
    }

    /**
     * Phases due at a micro-step, in plan order.
     *
     * @param microStep absolute micro-step counter; reduced modulo {@link #subSteps()}
     */
    public List<RegionTickPhase> phasesAt(int microStep) {
        final int step = Math.floorMod(microStep, subSteps);
        final List<RegionTickPhase> due = new ArrayList<>();
        for (RegionTickPhase phase : order) {
            if (offset(phase) == step) {
                due.add(phase);
            }
        }
        return List.copyOf(due);
    }

    /** Returns a plan with a new cycle length; offsets are reduced modulo it. */
    public RegionMicroPlan withSubSteps(int value) {
        if (value < 1 || value > MAX_SUBSTEPS) {
            throw new IllegalArgumentException(
                    "subSteps must be between 1 and " + MAX_SUBSTEPS + ": " + value);
        }
        final Map<RegionTickPhase, Integer> reduced = new EnumMap<>(RegionTickPhase.class);
        for (RegionTickPhase phase : order) {
            reduced.put(phase, Math.floorMod(offset(phase), value));
        }
        return new RegionMicroPlan(order, value, reduced);
    }

    /** Returns a plan with a new execution order; offsets are preserved. */
    public RegionMicroPlan withOrder(List<RegionTickPhase> newOrder) {
        return new RegionMicroPlan(newOrder, subSteps, offsets);
    }

    /**
     * Returns a plan with one phase offset changed. A phase that is not yet in
     * the plan is appended to the order.
     */
    public RegionMicroPlan withOffset(RegionTickPhase phase, int value) {
        Objects.requireNonNull(phase, "phase");
        if (value < 0 || value >= subSteps) {
            throw new IllegalArgumentException("offset for " + phase.id()
                    + " must be between 0 and " + (subSteps - 1) + ": " + value);
        }
        final List<RegionTickPhase> newOrder = new ArrayList<>(order);
        if (!contains(phase)) {
            newOrder.add(phase);
        }
        final Map<RegionTickPhase, Integer> newOffsets = new EnumMap<>(RegionTickPhase.class);
        newOffsets.putAll(offsets);
        newOffsets.put(phase, value);
        return new RegionMicroPlan(newOrder, subSteps, newOffsets);
    }

    /** One-line diagnostic for {@code /regiontick ... micro query}. */
    public String describe() {
        final StringBuilder builder = new StringBuilder();
        builder.append("substeps=").append(subSteps).append(" order=");
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            builder.append(order.get(i).id());
        }
        builder.append(" offsets=[");
        for (int i = 0; i < order.size(); i++) {
            if (i > 0) {
                builder.append(',');
            }
            final RegionTickPhase phase = order.get(i);
            builder.append(phase.id()).append('=').append(offset(phase));
        }
        builder.append(']');
        return builder.toString();
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof RegionMicroPlan plan)) {
            return false;
        }
        return subSteps == plan.subSteps && order.equals(plan.order)
                && offsets.equals(plan.offsets);
    }

    @Override
    public int hashCode() {
        return Objects.hash(order, offsets, subSteps);
    }

    @Override
    public String toString() {
        return "RegionMicroPlan[" + describe() + "]";
    }
}
