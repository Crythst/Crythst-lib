package io.mikaple.crythst.integration.minecraft.world;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.mikaple.crythst.api.world.RegionTickSchedule;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.fabric.network.RegionTickSync;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;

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
 * /regiontick <region> query
 * }</pre>
 *
 * <p>The controls are per-region. They do not change the global vanilla tick
 * rate, and they only affect the region's random-tick pass. Region names use
 * the same store suggestions as {@code /world region}.</p>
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
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.argument("region", StringArgumentType.word())
                        .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                                WorldRuntime.get(context.getSource().getLevel())
                                        .store().names(), builder))
                        .then(Commands.literal("freeze")
                                .executes(context -> freeze(context, true)))
                        .then(Commands.literal("unfreeze")
                                .executes(context -> freeze(context, false)))
                        .then(Commands.literal("rate")
                                .then(Commands.argument("rate",
                                                FloatArgumentType.floatArg(
                                                        RegionTickControl.MIN_RATE,
                                                        RegionTickControl.MAX_RATE))
                                        .executes(RegionTickCommand::rate)))
                        .then(Commands.literal("sprint")
                                .then(Commands.argument("ticks",
                                                IntegerArgumentType.integer(1, 1_000_000))
                                        .executes(RegionTickCommand::sprint))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::stopSprint)))
                        .then(Commands.literal("step")
                                .then(Commands.argument("ticks",
                                                IntegerArgumentType.integer(1, 1_000_000))
                                        .executes(RegionTickCommand::step))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::stopStep)))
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
        final float value = FloatArgumentType.getFloat(context, "rate");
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
        final int ticks = IntegerArgumentType.getInteger(context, "ticks");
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
        final int ticks = IntegerArgumentType.getInteger(context, "ticks");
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
        final String name = StringArgumentType.getString(context, "region");
        return runtime(context).region(name).orElseThrow(ERROR_UNKNOWN::create);
    }

    private static CommandSourceStack source(CommandContext<CommandSourceStack> context) {
        return context.getSource();
    }
}
