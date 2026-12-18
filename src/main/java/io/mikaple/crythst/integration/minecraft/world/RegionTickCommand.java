package io.mikaple.crythst.integration.minecraft.world;

import net.minecraft.server.permissions.PermissionCheck;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.FloatArgument;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.mikaple.crythst.api.world.RegionMicroPlan;
import io.mikaple.crythst.api.world.RegionTickPhase;
import io.mikaple.crythst.api.world.RegionTickSchedule;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.CommandSuggestions;
import io.mikaple.crythst.integration.fabric.network.BlockMicroServerNetworking;
import io.mikaple.crythst.integration.fabric.network.RegionTickSync;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateEvent;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;

import java.util.ArrayList;
import java.util.List;

/**
 * Dedicated per-region tick controls, modelled after vanilla {@code /tick}.
 *
 * <pre>{@code
 * /regiontick <region> freeze
 * /regiontick <region> unfreeze
 * /regiontick <region> rate <rate>
 * /regiontick <region> sprint <ticks>
 * /regiontick <region> sprint stop
 * /regiontick <region> step <ticks>
 * /regiontick <region> step stop
 * /regiontick <region> micro on|off|reset|query
 * /regiontick <region> micro order <entity,block_entity,random,...>
 * /regiontick <region> micro substeps <n>
 * /regiontick <region> micro offset <phase> <substep>
 * /regiontick <region> micro step [count]
 * /regiontick <region> visualize [on|off]
 * /regiontick <region> query
 * }</pre>
 *
 * <p>The controls are per-region. They do not change the global vanilla tick
 * rate. Micro-timing freezes the region and advances only the phases scheduled
 * for the current sub-tick, which makes it possible to observe and control
 * entity, block-entity and random-tick ordering one slice at a time. The
 * {@code visualize} toggle makes clients draw every entity inside the region
 * as a translucent colored glass block.</p>
 */
public final class RegionTickCommand {
    private static final SimpleCommandExceptionType ERROR_UNKNOWN =
            new SimpleCommandExceptionType(Component.literal("Unknown region"));
    private static final SimpleCommandExceptionType ERROR_DISABLED =
            new SimpleCommandExceptionType(Component.literal(
                    "Region is disabled; use /world region enable <name> first"));
    private static final SimpleCommandExceptionType ERROR_FROZEN =
            new SimpleCommandExceptionType(Component.literal(
                    "Region is frozen; use /regiontick <name> unfreeze first"));
    private static final SimpleCommandExceptionType ERROR_NOT_FROZEN =
            new SimpleCommandExceptionType(Component.literal(
                    "Region is not frozen; use /regiontick <name> freeze first"));
    private static final SimpleCommandExceptionType ERROR_MICRO_OFF =
            new SimpleCommandExceptionType(Component.literal(
                    "Micro-timing is disabled; use /regiontick <name> micro on first"));

    private RegionTickCommand() {
    }

    /** Registers the standalone {@code /regiontick} command. */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                CommandBuildContext buildContext,
                                Commands.CommandSelection selection) {
        dispatcher.register(root());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> root() {
        return Commands.literal("regiontick")
                .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                .then(Commands.argument("region", StringArgument.word())
                        .suggests(CommandSuggestions.serverOnly((server, source, builder) ->
                                SuggestionContext.suggest(
                                        source.level() instanceof ServerLevel level
                                                ? WorldRuntime.get(level).store().names()
                                                : List.of(),
                                        builder)))
                        .then(Commands.literal("freeze")
                                .executes(context -> freeze(context, true)))
                        .then(Commands.literal("unfreeze")
                                .executes(context -> freeze(context, false)))
                        .then(Commands.literal("rate")
                                .then(Commands.argument("rate",
                                                FloatArgument.floatArg(
                                                        RegionTickControl.MIN_RATE,
                                                        RegionTickControl.MAX_RATE))
                                        .executes(RegionTickCommand::rate)))
                        .then(Commands.literal("sprint")
                                .then(Commands.argument("ticks",
                                                IntegerArgument.integer(1, 1_000_000))
                                        .executes(RegionTickCommand::sprint))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::stopSprint)))
                        .then(Commands.literal("step")
                                .then(Commands.argument("ticks",
                                                IntegerArgument.integer(1, 1_000_000))
                                        .executes(RegionTickCommand::step))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::stopStep)))
                        .then(Commands.literal("micro")
                                .then(Commands.literal("on")
                                        .executes(RegionTickCommand::microOn))
                                .then(Commands.literal("off")
                                        .executes(RegionTickCommand::microOff))
                                .then(Commands.literal("reset")
                                        .executes(RegionTickCommand::microReset))
                                .then(Commands.literal("query")
                                        .executes(RegionTickCommand::microQuery))
                                .then(Commands.literal("order")
                                        .then(Commands.argument("phases",
                                                        StringArgument.greedyString())
                                                .executes(RegionTickCommand::microOrder)))
                                .then(Commands.literal("substeps")
                                        .then(Commands.argument("count",
                                                        IntegerArgument.integer(
                                                                1, RegionMicroPlan.MAX_SUBSTEPS))
                                                .executes(RegionTickCommand::microSubSteps)))
                                .then(Commands.literal("offset")
                                        .then(Commands.argument("phase",
                                                        StringArgument.word())
                                                .then(Commands.argument("step",
                                                                IntegerArgument.integer(
                                                                        0,
                                                                        RegionMicroPlan.MAX_SUBSTEPS - 1))
                                                        .executes(RegionTickCommand::microOffset))))
                                .then(Commands.literal("step")
                                        .then(Commands.argument("count",
                                                        IntegerArgument.integer(1, 1000))
                                                .executes(RegionTickCommand::microStep))
                                        .executes(context -> microStep(context, 1))))
                        .then(Commands.literal("blockmicro")
                                .then(Commands.literal("start")
                                        .executes(RegionTickCommand::blockMicroStart))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::blockMicroStop))
                                .then(Commands.literal("clear")
                                        .executes(RegionTickCommand::blockMicroClear))
                                .then(Commands.literal("query")
                                        .executes(RegionTickCommand::blockMicroQuery))
                                .then(Commands.literal("step")
                                        .then(Commands.argument("count",
                                                        IntegerArgument.integer(1, 256))
                                                .executes(RegionTickCommand::blockMicroStep))
                                        .executes(context -> blockMicroStep(context, 1)))
                                .then(Commands.literal("back")
                                        .then(Commands.argument("count",
                                                        IntegerArgument.integer(1, 256))
                                                .executes(RegionTickCommand::blockMicroBack))
                                        .executes(context -> blockMicroStep(context, -1)))
                                .then(Commands.literal("jump")
                                        .then(Commands.argument("row",
                                                        IntegerArgument.integer(
                                                                0, BlockUpdateRecorder.MAX_ROWS - 1))
                                                .executes(RegionTickCommand::blockMicroJump))))
                        .then(Commands.literal("visualize")
                                .then(Commands.literal("on")
                                        .executes(context -> visualize(context, true)))
                                .then(Commands.literal("off")
                                        .executes(context -> visualize(context, false)))
                                .executes(context -> visualize(context,
                                        !runtime(context).tickControl(
                                                region(context).name()).visualize())))
                        .then(Commands.literal("query")
                                .executes(RegionTickCommand::query)));
    }

    private static int freeze(CommandContext<CommandSourceStack> context,
                              boolean frozen) throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        if (frozen) {
            control.freeze();
        } else {
            if (!region.enabled()) {
                throw ERROR_DISABLED.create();
            }
            control.unfreeze();
            activate(runtime, region);
        }
        source(context).sendSuccess(() -> Component.literal(
                (frozen ? "Froze " : "Unfroze ") + "region " + region.name()
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int rate(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        if (!region.enabled()) {
            throw ERROR_DISABLED.create();
        }
        final float value = FloatArgument.getFloat(context, "rate");
        final RegionTickControl control = runtime.tickControl(region.name());
        control.rate(value);
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " tick rate=" + control.rate()
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int sprint(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        if (!region.enabled()) {
            throw ERROR_DISABLED.create();
        }
        final RegionTickControl control = runtime.tickControl(region.name());
        if (control.frozen()) {
            throw ERROR_FROZEN.create();
        }
        final int ticks = IntegerArgument.getInteger(context, "ticks");
        control.sprint(ticks);
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " sprinting for " + ticks
                        + " server tick(s) | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int stopSprint(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        runtime.tickControl(region.name()).stopSprint();
        source(context).sendSuccess(() -> Component.literal(
                "Stopped region sprint " + region.name()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int step(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        if (!region.enabled()) {
            throw ERROR_DISABLED.create();
        }
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.frozen()) {
            throw ERROR_NOT_FROZEN.create();
        }
        final int ticks = IntegerArgument.getInteger(context, "ticks");
        control.step(ticks);
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " stepping " + ticks
                        + " server tick(s) | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int stopStep(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        runtime.tickControl(region.name()).stopStep();
        source(context).sendSuccess(() -> Component.literal(
                "Stopped region step " + region.name()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int blockMicroStart(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final ServerLevel level = runtime.level();
        BlockUpdateRecorder.begin(level, region);
        BlockMicroServerNetworking.broadcast(level);
        source(context).sendSuccess(() -> Component.literal(
                "Block micro recording started for " + region.name()
                        + " | region frozen automatically; use step/back/jump; "
                        + "stop restores the previous freeze"), true);
        return 1;
    }

    private static int blockMicroStop(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final ServerLevel level = runtime.level();
        BlockUpdateRecorder.stop(level);
        final BlockUpdateRecorder.Status status = BlockUpdateRecorder.status(level);
        BlockMicroServerNetworking.broadcast(level);
        source(context).sendSuccess(() -> Component.literal(
                "Block micro recording stopped for " + region.name()
                        + " | rows=" + status.totalRows()
                        + " seen=" + status.seen()
                        + " stored=" + status.stored()
                        + " autoFrozenRegion=" + status.autoFrozenRegion()), true);
        return 1;
    }

    private static int blockMicroClear(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        BlockUpdateRecorder.clear(runtime.level());
        BlockMicroServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Cleared block micro session for " + region.name()), true);
        return 1;
    }

    private static int blockMicroQuery(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final BlockUpdateRecorder.Status status = BlockUpdateRecorder.status(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Block micro " + region.name()
                        + " recording=" + status.recording()
                        + " rows=" + status.totalRows()
                        + " cursor=" + status.cursor()
                        + " seen=" + status.seen()
                        + " stored=" + status.stored()
                        + " truncatedTicks=" + status.truncatedTickCount()), false);
        if (!status.sessionActive()) {
            source(context).sendSuccess(() -> Component.literal(
                    "  no session; use /regiontick " + region.name()
                            + " blockmicro start"), false);
            return 1;
        }
        source(context).sendSuccess(() -> Component.literal(
                "  current=" + (status.current() == null
                        ? "none" : status.current().describe())), false);
        source(context).sendSuccess(() -> Component.literal(
                "  next=" + (status.next() == null
                        ? "none" : status.next().describe())), false);
        source(context).sendSuccess(() -> Component.literal(
                "  firstTick=" + (status.firstTick() == null ? "none" : status.firstTick())
                        + " lastTick=" + (status.lastTick() == null ? "none" : status.lastTick())
                        + " autoFrozenRegion=" + status.autoFrozenRegion()
                        + " | step/back/jump; stop restores the previous freeze"), false);
        return 1;
    }

    private static int blockMicroStep(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        return blockMicroStep(context, IntegerArgument.getInteger(context, "count"));
    }

    private static int blockMicroBack(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        return blockMicroStep(context, -IntegerArgument.getInteger(context, "count"));
    }

    private static int blockMicroJump(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final int row = IntegerArgument.getInteger(context, "row");
        return blockMicroFeedback(context, BlockUpdateRecorder.jump(
                runtime(context).level(), row));
    }

    private static int blockMicroStep(CommandContext<CommandSourceStack> context, int delta)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final ServerLevel level = runtime.level();
        final RegionTickControl control = runtime.tickControl(region.name());
        final boolean frozen = level.getServer() != null
                && level.getServer().tickRateManager().isFrozen();
        if (!frozen && !control.frozen()) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "Region " + region.name() + " is not frozen; use /regiontick "
                            + region.name() + " blockmicro start (auto-freezes) or freeze it first"))
                    .create();
        }
        return blockMicroFeedback(context, BlockUpdateRecorder.step(level, delta));
    }

    private static int blockMicroFeedback(CommandContext<CommandSourceStack> context,
                                          BlockUpdateRecorder.StepResult result)
            throws CommandSyntaxException {
        if (!result.recording()) {
            throw new SimpleCommandExceptionType(Component.literal(
                    "No block micro session; use /regiontick <region> blockmicro start"))
                    .create();
        }
        if (result.event() != null) {
            final BlockUpdateEvent event = result.event();
            source(context).sendSuccess(() -> Component.literal(
                    "Block micro [" + (result.cursor() + 1) + "/" + result.totalRows() + "] "
                            + event.describe()), false);
        } else if (result.advancedTick()) {
            source(context).sendSuccess(() -> Component.literal(
                    "Block micro: advanced one game tick; run step again to inspect it"), true);
        } else {
            source(context).sendSuccess(() -> Component.literal(
                    "Block micro: cursor " + (result.cursor() < 0 ? "before start" : "at end")
                            + " (" + result.totalRows() + " rows)"), false);
        }
        BlockMicroServerNetworking.broadcast(runtime(context).level());
        return 1;
    }

    private static int microOn(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.microEnabled()) {
            control.enableMicro(RegionMicroPlan.defaults());
        }
        // Micro-stepping is only safe while vanilla has stopped ticking the
        // region; otherwise entities and chunks would advance twice.
        control.freeze();
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro-timing on (frozen) | "
                        + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microOff(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        control.disableMicro();
        if (region.enabled()) {
            control.unfreeze();
            activate(runtime, region);
        }
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro-timing off (unfrozen) | "
                        + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microReset(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        control.resetMicro();
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro cursor reset | "
                        + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microQuery(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " " + control.describe()), false);
        final RegionMicroPlan plan = control.microPlan();
        if (plan == null) {
            source(context).sendSuccess(() -> Component.literal(
                    "  micro=off (use /regiontick " + region.name() + " micro on)"), false);
            return 1;
        }
        source(context).sendSuccess(() -> Component.literal(
                "  plan: " + plan.describe()), false);
        source(context).sendSuccess(() -> Component.literal(
                "  currentStep=" + control.currentMicroStep()
                        + " dueNow=" + plan.phasesAt(control.currentMicroStep())), false);
        return 1;
    }

    private static int microOrder(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final List<RegionTickPhase> order = parsePhases(
                StringArgument.getString(context, "phases"));
        final RegionMicroPlan plan = control.microEnabled()
                ? control.microPlan() : RegionMicroPlan.defaults();
        try {
            control.enableMicro(plan.withOrder(order));
        } catch (RuntimeException error) {
            throw commandError(error);
        }
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro order=" + order
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microSubSteps(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final int count = IntegerArgument.getInteger(context, "count");
        final RegionMicroPlan plan = control.microEnabled()
                ? control.microPlan() : RegionMicroPlan.defaults();
        try {
            control.enableMicro(plan.withSubSteps(count));
        } catch (RuntimeException error) {
            throw commandError(error);
        }
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro substeps=" + count
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microOffset(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final RegionTickPhase phase;
        try {
            phase = RegionTickPhase.parse(
                    StringArgument.getString(context, "phase"));
        } catch (IllegalArgumentException error) {
            throw commandError(error);
        }
        final int step = IntegerArgument.getInteger(context, "step");
        final RegionMicroPlan plan = control.microEnabled()
                ? control.microPlan() : RegionMicroPlan.defaults();
        try {
            control.enableMicro(plan.withOffset(phase, step));
        } catch (RuntimeException error) {
            throw commandError(error);
        }
        activate(runtime, region);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro " + phase.id() + "=" + step
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int microStep(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        return microStep(context, IntegerArgument.getInteger(context, "count"));
    }

    private static int microStep(CommandContext<CommandSourceStack> context, int count)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.frozen()) {
            throw ERROR_NOT_FROZEN.create();
        }
        if (!control.microEnabled()) {
            throw ERROR_MICRO_OFF.create();
        }
        RegionMicroExecutor.MicroResult last = null;
        for (int i = 0; i < count; i++) {
            last = RegionTickService.microStepNow(runtime, region);
        }
        final RegionMicroExecutor.MicroResult result = last;
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " micro x" + count
                        + " currentStep=" + control.currentMicroStep()
                        + (result == null ? "" : " | " + result.summary())
                        + " | " + control.describe()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return count;
    }

    private static int visualize(CommandContext<CommandSourceStack> context,
                                 boolean enabled) throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        control.visualize(enabled);
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " glass visualization "
                        + (enabled ? "on" : "off")), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static WorldRegion enabledRegion(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRegion region = region(context);
        if (!region.enabled()) {
            throw ERROR_DISABLED.create();
        }
        return region;
    }

    private static List<RegionTickPhase> parsePhases(String raw)
            throws CommandSyntaxException {
        final List<RegionTickPhase> phases = new ArrayList<>();
        for (String token : raw.split("[,\\s]+")) {
            if (token.isBlank()) {
                continue;
            }
            try {
                phases.add(RegionTickPhase.parse(token));
            } catch (IllegalArgumentException error) {
                throw new SimpleCommandExceptionType(
                        Component.literal(error.getMessage())).create();
            }
        }
        if (phases.isEmpty()) {
            throw new SimpleCommandExceptionType(
                    Component.literal("Expected at least one phase")).create();
        }
        return phases;
    }

    private static CommandSyntaxException commandError(RuntimeException error) {
        final String message = error.getMessage() == null
                ? error.getClass().getSimpleName() : error.getMessage();
        return new SimpleCommandExceptionType(Component.literal(message)).create();
    }

    private static int query(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final WorldRuntime.RegionClock clock = runtime.clock(region.name());
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " " + control.describe()), false);
        source(context).sendSuccess(() -> Component.literal(
                "  enabled=" + region.enabled()
                        + " auto=" + region.tickSettings().autoTick()
                        + " random=" + region.tickSettings().randomTicks()
                        + " interval=" + region.tickSettings().intervalTicks()
                        + " effectiveInterval="
                        + control.effectiveIntervalTicks(
                        region.tickSettings().intervalTicks())
                        + " lastTick=" + (clock.lastTick() == RegionTickSchedule.NEVER
                        ? "never" : Long.toString(clock.lastTick()))
                        + " chunkCursor=" + clock.chunkCursor()), false);
        return 1;
    }

    private static void activate(WorldRuntime runtime, WorldRegion region) {
        runtime.put(region.withTickSettings(
                RegionTickControl.activeSettings(region.tickSettings())));
    }

    private static WorldRuntime runtime(CommandContext<CommandSourceStack> context) {
        return WorldRuntime.get(context.getSource().getLevel());
    }

    private static WorldRegion region(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final String name = StringArgument.getString(context, "region");
        return runtime(context).region(name).orElseThrow(ERROR_UNKNOWN::create);
    }

    private static CommandSourceStack source(CommandContext<CommandSourceStack> context) {
        return context.getSource();
    }
}
