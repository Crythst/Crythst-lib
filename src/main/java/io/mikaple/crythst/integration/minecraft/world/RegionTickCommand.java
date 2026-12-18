package io.mikaple.crythst.integration.minecraft.world;

import net.minecraft.server.permissions.PermissionCheck;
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
import io.mikaple.crythst.integration.minecraft.CommandSuggestions;
import io.mikaple.crythst.integration.fabric.network.RegionTickSync;
import io.mikaple.crythst.integration.fabric.network.SubtickServerNetworking;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvent;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickSession;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.permissions.Permissions;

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
 * /regiontick <region> subtick start|stop|clear|query
 * /regiontick <region> subtick step [count]
 * /regiontick <region> subtick autostep
 * /regiontick <region> subtick autodelay <seconds>
 * /regiontick <region> subtick autostop
 * /regiontick <region> subtick autonexttick
 * /regiontick <region> visualize [on|off]
 * /regiontick <region> query
 * }</pre>
 *
 * <p>Steps are executed immediately and synchronously by the level's
 * {@link RegionTickManager}; they do not wait for the next vanilla server tick.
 * Subtick mode is live and steps one update at a time (neighbour/shape update,
 * scheduled block/fluid tick, block event, entity tick or block-entity tick;
 * random ticks are excluded). Each update exposes its explicit phase and
 * resulting block-state changes in the current live snapshot; no history is
 * recorded.</p>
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
    private static final SimpleCommandExceptionType ERROR_SUBTICK_OFF =
            new SimpleCommandExceptionType(Component.literal(
                    "Subtick is inactive; use /regiontick <name> subtick start first"));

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
                .then(Commands.argument("region", StringArgumentType.word())
                        .suggests(CommandSuggestions.serverOnly((server, source, builder) ->
                                SharedSuggestionProvider.suggest(
                                        source.getLevel() instanceof ServerLevel level
                                                ? WorldRuntime.get(level).store().names()
                                                : List.of(),
                                        builder)))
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
                                                IntegerArgumentType.integer(1, 1000))
                                        .executes(RegionTickCommand::step)))
                        .then(Commands.literal("subtick")
                                .then(Commands.literal("start")
                                        .executes(RegionTickCommand::subtickStart))
                                .then(Commands.literal("stop")
                                        .executes(RegionTickCommand::subtickStop))
                                .then(Commands.literal("clear")
                                        .executes(RegionTickCommand::subtickClear))
                                .then(Commands.literal("query")
                                        .executes(RegionTickCommand::subtickQuery))
                                .then(Commands.literal("step")
                                        .then(Commands.argument("count",
                                                        IntegerArgumentType.integer(1, 1000))
                                                .executes(RegionTickCommand::subtickStep))
                                        .executes(context -> subtickStep(context, 1)))
                                .then(Commands.literal("autostep")
                                        .executes(RegionTickCommand::toggleAutoStep))
                                .then(Commands.literal("autodelay")
                                        .then(Commands.argument("seconds",
                                                        FloatArgumentType.floatArg(0.01F, 60.0F))
                                                .executes(RegionTickCommand::autoDelay))
                                        .executes(RegionTickCommand::autoDelayQuery))
                                .then(Commands.literal("autostop")
                                        .executes(RegionTickCommand::toggleAutoStop))
                                .then(Commands.literal("autonexttick")
                                        .executes(RegionTickCommand::toggleAutoNextTick)))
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
            final RegionTickManager manager = runtime.tickManager();
            if (manager.subtickActive(region.name())) {
                manager.stopSubtick(region);
                SubtickServerNetworking.broadcast(runtime.level());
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
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        if (!control.frozen()) {
            throw ERROR_NOT_FROZEN.create();
        }
        final int ticks = IntegerArgumentType.getInteger(context, "ticks");
        final RegionTickManager.StepResult result =
                runtime.tickManager().stepRegionNow(region, ticks);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " stepped " + ticks
                        + " server tick(s) immediately | " + result.summary()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int subtickStart(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickManager manager = runtime.tickManager();
        final SubtickSession session = manager.startSubtick(region);
        activate(runtime, region);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick live mode started for " + region.name()
                        + " | region frozen; use subtick step to execute updates one by one"
                        + " | frozenOnStop=" + session.unfreezeOnStop()), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int subtickStop(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickManager manager = runtime.tickManager();
        final SubtickSession session = manager.stopSubtick(region);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick live mode stopped for " + region.name()
                        + (session == null ? " (was inactive)" : "")), true);
        RegionTickSync.notifyChanged(runtime.level());
        return 1;
    }

    private static int subtickClear(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        runtime.tickManager().clearSubtick(region);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Cleared live subtick events for " + region.name()), true);
        return 1;
    }

    private static int subtickQuery(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickManager manager = runtime.tickManager();
        final SubtickSession session = manager.activeSession(region.name());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick " + region.name()
                        + (session == null ? " inactive" : " active")
                        + (session == null ? "" : " update=" + session.update()
                        + " tick=" + session.gameTime()
                        + " events=" + session.eventCount()
                        + " pendingUpdates=" + manager.pendingUpdates(region.name())
                        + " autostep=" + (session.autoStepEnabled() ? "on" : "off")
                        + " autodelay=" + String.format(java.util.Locale.ROOT, "%.3fs",
                        session.autoDelayMillis() / 1000.0)
                        + " autoStopOnBlockChange=" + (session.autoStopOnBlockChange()
                        ? "on" : "off")
                        + " autoNextTick=" + (session.autoNextTick() ? "on" : "off")
                        + " frozen=" + runtime.tickControl(region.name()).frozen())),
                false);
        if (session == null) {
            source(context).sendSuccess(() -> Component.literal(
                    "  use /regiontick " + region.name() + " subtick start"), false);
            return 1;
        }
        final List<SubtickEvent> events = session.events();
        final int shown = Math.min(events.size(), 8);
        for (int i = Math.max(0, events.size() - shown); i < events.size(); i++) {
            final SubtickEvent event = events.get(i);
            source(context).sendSuccess(() -> Component.literal(
                    "  " + event.describe()
                            + (event.phase().isBlank() ? "" : " [" + event.phase() + "]")
                            + (event.detail().isBlank() ? "" : " | " + event.detail())),
                    false);
        }
        return 1;
    }

    private static int subtickStep(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        return subtickStep(context, IntegerArgumentType.getInteger(context, "count"));
    }

    private static int subtickStep(CommandContext<CommandSourceStack> context, int count)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final RegionTickManager manager = runtime.tickManager();
        if (!manager.subtickActive(region.name())) {
            throw ERROR_SUBTICK_OFF.create();
        }
        if (!control.frozen()) {
            throw ERROR_NOT_FROZEN.create();
        }
        final RegionTickManager.UpdateResult result =
                manager.stepUpdatesNow(region, count);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick " + region.name() + " update-by-update | " + result.summary()
                        + (result.updates() == 0
                        ? " (no pending updates; place/change a block or schedule a tick inside the region)"
                        : "")), true);
        final List<SubtickEvent> events = result.events();
        if (!events.isEmpty()) {
            final SubtickEvent last = events.get(events.size() - 1);
            source(context).sendSuccess(() -> Component.literal(
                    "  phase=" + last.phase() + " last: " + last.describe()
                            + (last.detail().isBlank() ? "" : " | " + last.detail())), false);
        }
        RegionTickSync.notifyChanged(runtime.level());
        return Math.max(1, result.updates());
    }

    private static SubtickSession requireSession(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final RegionTickManager manager = runtime.tickManager();
        if (!manager.subtickActive(region.name())) {
            throw ERROR_SUBTICK_OFF.create();
        }
        final SubtickSession session = manager.activeSession(region.name());
        if (session == null) {
            throw ERROR_SUBTICK_OFF.create();
        }
        return session;
    }

    private static int toggleAutoStep(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final SubtickSession session = requireSession(context);
        if (!runtime.tickControl(region.name()).frozen()) {
            throw ERROR_NOT_FROZEN.create();
        }
        final boolean enabled = !session.autoStepEnabled();
        session.setAutoStep(enabled);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick autostep " + (enabled ? "ON" : "OFF")
                        + " for " + region.name()
                        + " | delay=" + session.autoDelayMillis() + "ms"
                        + " stopOnBlockChange=" + session.autoStopOnBlockChange()
                        + " autoNextTick=" + session.autoNextTick()), true);
        return 1;
    }

    private static int autoDelay(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final SubtickSession session = requireSession(context);
        final float seconds = FloatArgumentType.getFloat(context, "seconds");
        final int millis = Math.max(10, Math.min(60_000, Math.round(seconds * 1000.0F)));
        session.setAutoDelayMillis(millis);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick autodelay for " + region.name() + " set to "
                        + String.format(java.util.Locale.ROOT, "%.3fs", millis / 1000.0)), true);
        return 1;
    }

    private static int autoDelayQuery(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRegion region = enabledRegion(context);
        final SubtickSession session = requireSession(context);
        source(context).sendSuccess(() -> Component.literal(
                "Subtick autodelay for " + region.name() + " is "
                        + String.format(java.util.Locale.ROOT, "%.3fs",
                        session.autoDelayMillis() / 1000.0)), false);
        return 1;
    }

    private static int toggleAutoStop(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final SubtickSession session = requireSession(context);
        final boolean enabled = !session.autoStopOnBlockChange();
        session.setAutoStopOnBlockChange(enabled);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick autostep stops on block change: " + (enabled ? "ON" : "OFF")
                        + " for " + region.name()
                        + (enabled ? "" : " (continues through block changes)")), true);
        return 1;
    }

    private static int toggleAutoNextTick(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = enabledRegion(context);
        final SubtickSession session = requireSession(context);
        final boolean enabled = !session.autoNextTick();
        session.setAutoNextTick(enabled);
        SubtickServerNetworking.broadcast(runtime.level());
        source(context).sendSuccess(() -> Component.literal(
                "Subtick autostep automatically advances to next tick: "
                        + (enabled ? "ON" : "OFF") + " for " + region.name()), true);
        return 1;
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

    private static int query(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final WorldRuntime runtime = runtime(context);
        final WorldRegion region = region(context);
        final RegionTickControl control = runtime.tickControl(region.name());
        final WorldRuntime.RegionClock clock = runtime.clock(region.name());
        final SubtickSession session = runtime.tickManager().activeSession(region.name());
        source(context).sendSuccess(() -> Component.literal(
                "Region " + region.name() + " " + control.describe()), false);
        source(context).sendSuccess(() -> Component.literal(
                "  subtick=" + (session == null ? "inactive"
                        : "active update=" + session.update() + " events=" + session.eventCount()
                        + " pendingUpdates=" + runtime.tickManager()
                        .pendingUpdates(region.name()))), false);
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
