package io.mikaple.crythst.integration.minecraft.world.blockmicro;

/**
 * One category of block-update work observed inside a single game tick.
 *
 * <p>These are the execution points that determine redstone micro-timing:
 * neighbor updates, shape updates and scheduled block/fluid ticks. The recorder
 * only observes them; it never reorders or suppresses vanilla calls.</p>
 */
public enum BlockUpdateKind {
    /** A neighbour update issued by {@code CollectingNeighborUpdater}. */
    NEIGHBOR("neighbor"),
    /** A shape update issued by {@code CollectingNeighborUpdater}. */
    SHAPE("shape"),
    /** A scheduled block tick executed by {@code ServerLevel#tickBlock}. */
    SCHEDULED_BLOCK("scheduled_block"),
    /** A scheduled fluid tick executed by {@code ServerLevel#tickFluid}. */
    SCHEDULED_FLUID("scheduled_fluid");

    private final String id;

    BlockUpdateKind(String id) {
        this.id = id;
    }

    /** Stable command/text id. */
    public String id() {
        return id;
    }
}
