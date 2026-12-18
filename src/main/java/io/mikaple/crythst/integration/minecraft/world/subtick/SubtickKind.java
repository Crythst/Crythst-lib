package io.mikaple.crythst.integration.minecraft.world.subtick;

/**
 * One category of live work observed inside a controlled region tick.
 *
 * <p>These are the execution points that determine redstone micro-timing:
 * neighbour updates, shape updates, scheduled block/fluid ticks and the other
 * level events a region can perform. Subtick observation is live: events are
 * reported while the manager actually executes a tick, not replayed from a
 * recorded history.</p>
 */
public enum SubtickKind {
    /** A neighbour update issued by {@code CollectingNeighborUpdater}. */
    NEIGHBOR("neighbor"),
    /** A shape update issued by {@code CollectingNeighborUpdater}. */
    SHAPE("shape"),
    /** A scheduled block tick executed by {@code ServerLevel#tickBlock}. */
    SCHEDULED_BLOCK("scheduled_block"),
    /** A scheduled fluid tick executed by {@code ServerLevel#tickFluid}. */
    SCHEDULED_FLUID("scheduled_fluid"),
    /** One random block/fluid tick position inside a chunk. */
    RANDOM_TICK("random_tick"),
    /** A scheduled block or fluid tick entering the pending queue. */
    ADD_SCHEDULED_TICK("add_scheduled_tick"),
    /** A direct block-state change through {@code Level#setBlock}. */
    SET_BLOCK("set_block"),
    /** A block event dispatched through {@code Level#blockEvent}. */
    BLOCK_EVENT("block_event"),
    /** A non-player entity tick executed by {@code ServerLevel#tickNonPassenger}. */
    ENTITY_TICK("entity_tick"),
    /** A block-entity ticker executed by {@code Level#tickBlockEntities}. */
    BLOCK_ENTITY_TICK("block_entity_tick"),
    /** A game event posted to the level's game-event dispatcher. */
    GAME_EVENT("game_event");

    private final String id;

    SubtickKind(String id) {
        this.id = id;
    }

    /** Stable command/text id. */
    public String id() {
        return id;
    }

    /**
     * Stable execution-phase id used to group related rows on the client.
     *
     * <p>Scheduled enqueue and execution share the {@code scheduled} phase so a
     * pending tick can be followed into the tick that eventually drains it.</p>
     */
    public String phaseId() {
        return switch (this) {
            case SCHEDULED_BLOCK -> "scheduled_block";
            case SCHEDULED_FLUID -> "scheduled_fluid";
            case ADD_SCHEDULED_TICK -> "schedule_enqueue";
            case NEIGHBOR -> "neighbor_update";
            case SHAPE -> "shape_update";
            case RANDOM_TICK -> "random_tick";
            case SET_BLOCK -> "set_block";
            case BLOCK_EVENT -> "block_event";
            case ENTITY_TICK -> "entity_tick";
            case BLOCK_ENTITY_TICK -> "block_entity_tick";
            case GAME_EVENT -> "game_event";
        };
    }
}
