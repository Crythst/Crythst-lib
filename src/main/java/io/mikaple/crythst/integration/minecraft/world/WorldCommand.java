package io.mikaple.crythst.integration.minecraft.world;

import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import io.mikaple.crythst.api.perm.CrythstPermissions;
import io.mikaple.crythst.api.world.FillMode;
import io.mikaple.crythst.api.world.RegionAttributes;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldEditBackend;
import io.mikaple.crythst.api.world.WorldEditBackends;
import io.mikaple.crythst.api.world.WorldEditOptions;
import io.mikaple.crythst.api.world.WorldEditResult;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.CommandSuggestions;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.arguments.blocks.BlockStateArgument;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.arguments.coordinates.ColumnPosArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.server.level.ColumnPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.Locale;

/**
 * {@code /crythstworld} (alias {@code /world}) region, edit and save commands.
 *
 * <p>All subcommands require gamemaster permission. Save deletion additionally
 * requires the exact save name and the literal {@code confirm} token.</p>
 *
 * <p>The command class is self-contained and is wired by
 * {@link WorldModule#registerCommands(CommandDispatcher, CommandBuildContext,
 * Commands.CommandSelection)}; the main Crythst command class is untouched.</p>
 */
public final class WorldCommand {
    private static final SimpleCommandExceptionType ERROR_OPTIONS =
            new SimpleCommandExceptionType(Component.literal(
                    "unknown edit options (expected silent, no-updates or all-updates)"));
    private static final SimpleCommandExceptionType ERROR_MODE =
            new SimpleCommandExceptionType(Component.literal(
                    "unknown fill mode (expected replace, hollow, outline or keep)"));
    private static final int LIST_LIMIT = 50;
    private static final String NODE_WORLD = "crythst.world";
    private static final String NODE_REGION = NODE_WORLD + ".region";
    private static final String NODE_SAVES = NODE_WORLD + ".saves";
    private static final String NODE_BACKEND = NODE_WORLD + ".backend";
    private static final String NODE_STATUS = NODE_WORLD + ".status";
    private static final String NODE_SET = NODE_WORLD + ".set";
    private static final String NODE_FILL = NODE_WORLD + ".fill";
    private static final String NODE_CLONE = NODE_WORLD + ".clone";
    private static final String NODE_CLEAR = NODE_WORLD + ".clear";
    private static final String[] WORLD_NODES = {
            NODE_WORLD, NODE_BACKEND, NODE_STATUS,
            NODE_REGION, NODE_REGION + ".create", NODE_REGION + ".remove",
            NODE_REGION + ".list", NODE_REGION + ".info", NODE_REGION + ".setattr",
            NODE_REGION + ".enable", NODE_REGION + ".disable",
            NODE_SET, NODE_FILL, NODE_CLONE, NODE_CLEAR,
            NODE_SAVES, NODE_SAVES + ".list", NODE_SAVES + ".delete"
    };

    private WorldCommand() {
    }

    /** Registers the primary command and the {@code /world} alias. */
    public static void register(CommandDispatcher<CommandSourceStack> dispatcher,
                                CommandBuildContext buildContext,
                                Commands.CommandSelection selection) {
        final var primary = dispatcher.register(buildRoot(buildContext));
        dispatcher.register(Commands.literal("world")
                .requires(CrythstPermissions.requireAny(WORLD_NODES))
                .redirect(primary));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> buildRoot(
            CommandBuildContext buildContext) {
        return Commands.literal("crythstworld")
                .requires(CrythstPermissions.requireAny(WORLD_NODES))
                .then(regionNode())
                .then(editNode(buildContext))
                .then(Commands.literal("backend")
                        .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_BACKEND))
                        .executes(WorldCommand::backend))
                .then(Commands.literal("status")
                        .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_STATUS))
                        .executes(WorldCommand::status))
                .then(savesNode());
    }

    private static LiteralArgumentBuilder<CommandSourceStack> regionNode() {
        return Commands.literal("region")
                .then(Commands.literal("create")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".create"))
                        .then(regionName("name")
                                .then(Commands.argument("from", ColumnPosArgument.columnPos())
                                        .then(Commands.argument("to", ColumnPosArgument.columnPos())
                                                .executes(WorldCommand::createRegionFromColumns)))))
                .then(Commands.literal("create-exact")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".create"))
                        .then(regionName("name")
                                .then(Commands.argument("west", IntegerArgument.integer())
                                        .then(Commands.argument("north", IntegerArgument.integer())
                                                .then(Commands.argument("east", IntegerArgument.integer())
                                                        .then(Commands.argument("south", IntegerArgument.integer())
                                                                .then(Commands.argument("minY", IntegerArgument.integer())
                                                                        .then(Commands.argument("maxY",
                                                                                        IntegerArgument.integer())
                                                                                .executes(WorldCommand::createRegion)))))))))
                .then(Commands.literal("list")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".list"))
                        .executes(WorldCommand::listRegions))
                .then(Commands.literal("remove")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".remove"))
                        .then(regionName("name").executes(WorldCommand::removeRegion)))
                .then(Commands.literal("info")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".info"))
                        .then(regionName("name").executes(WorldCommand::regionInfo)))
                .then(Commands.literal("setattr")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".setattr"))
                        .then(regionName("name")
                                .then(Commands.argument("key", StringArgument.word())
                                        .then(Commands.argument("value", StringArgument.string())
                                                .executes(WorldCommand::setAttribute)))))
                .then(Commands.literal("enable")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".enable"))
                        .then(regionName("name").executes(ctx -> setEnabled(ctx, true))))
                .then(Commands.literal("disable")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_REGION, NODE_REGION + ".disable"))
                        .then(regionName("name").executes(ctx -> setEnabled(ctx, false))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> editNode(
            CommandBuildContext buildContext) {
        return Commands.literal("set")
                .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_SET))
                .then(Commands.argument("pos", BlockPosArgument.blockPos())
                        .then(Commands.argument("block", BlockStateArgument.block())
                                .executes(ctx -> setBlock(ctx, WorldEditOptions.defaults()))
                                .then(flagsArgument()
                                        .executes(ctx -> setBlock(ctx, parseOptions(ctx, "flags"))))))
                .then(Commands.literal("fill")
                        .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_FILL))
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .then(Commands.argument("block",
                                                        BlockStateArgument.block())
                                                .executes(WorldCommand::fillDefault)
                                                .then(Commands.argument("mode_or_flags",
                                                                StringArgument.word())
                                                        .suggests(CommandSuggestions.serverOnly(
                                                                (server, source, builder) ->
                                                                        SuggestionContext.suggest(
                                                                                fillOrFlagSuggestions(), builder)))
                                                        .executes(WorldCommand::fillOneToken)
                                                        .then(flagsArgument()
                                                                .executes(WorldCommand::fillTwoTokens)))))))
                .then(Commands.literal("clone")
                        .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_CLONE))
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .then(Commands.argument("target", BlockPosArgument.blockPos())
                                                .executes(ctx -> cloneRegion(ctx,
                                                        WorldEditOptions.defaults()))
                                                .then(flagsArgument().executes(ctx ->
                                                        cloneRegion(ctx,
                                                                parseOptions(ctx, "flags"))))))))
                .then(Commands.literal("clear")
                        .requires(CrythstPermissions.requireAny(NODE_WORLD, NODE_CLEAR))
                        .then(Commands.argument("from", BlockPosArgument.blockPos())
                                .then(Commands.argument("to", BlockPosArgument.blockPos())
                                        .executes(ctx -> clearRegion(ctx,
                                                WorldEditOptions.defaults()))
                                        .then(flagsArgument().executes(ctx ->
                                                clearRegion(ctx,
                                                        parseOptions(ctx, "flags")))))));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> savesNode() {
        return Commands.literal("saves")
                .then(Commands.literal("list")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_SAVES, NODE_SAVES + ".list"))
                        .executes(WorldCommand::listSaves))
                .then(Commands.literal("delete")
                        .requires(CrythstPermissions.requireAny(
                                NODE_WORLD, NODE_SAVES, NODE_SAVES + ".delete"))
                        .then(Commands.argument("name", StringArgument.word())
                                .executes(ctx -> deleteSave(ctx, false))
                                .then(Commands.literal("confirm")
                                        .executes(ctx -> deleteSave(ctx, true)))));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> regionName(String name) {
        return Commands.argument(name, StringArgument.word())
                .suggests(CommandSuggestions.serverOnly((server, source, builder) ->
                        SuggestionContext.suggest(
                                source.level() instanceof ServerLevel level
                                        ? WorldRuntime.get(level).store().names()
                                        : List.of(),
                                builder)));
    }

    private static RequiredArgumentBuilder<CommandSourceStack, String> flagsArgument() {
        return Commands.argument("flags", StringArgument.word())
                .suggests(CommandSuggestions.serverOnly((server, source, builder) ->
                        SuggestionContext.suggest(
                                List.of("silent", "no-updates", "all-updates"), builder)));
    }

    private static List<String> fillOrFlagSuggestions() {
        return List.of("replace", "hollow", "outline", "keep",
                "silent", "no-updates", "all-updates");
    }

    private static WorldEditOptions parseOptions(CommandContext<CommandSourceStack> context,
                                                  String argument) throws CommandSyntaxException {
        return parseOptionsToken(StringArgument.getString(context, argument));
    }

    private static WorldEditOptions parseOptionsToken(String token) throws CommandSyntaxException {
        return switch (token.trim().toLowerCase(Locale.ROOT)) {
            case "silent" -> WorldEditOptions.silent();
            case "no-updates", "noupdates", "no_updates" -> WorldEditOptions.noUpdates();
            case "all-updates", "allupdates", "all" -> WorldEditOptions.allUpdates();
            default -> throw ERROR_OPTIONS.create();
        };
    }

    private static FillMode parseModeToken(String token) throws CommandSyntaxException {
        try {
            return FillMode.valueOf(token.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException error) {
            throw ERROR_MODE.create();
        }
    }

    private static int createRegionFromColumns(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final ServerLevel level = source.getLevel();
        try {
            final ColumnPos from = ColumnPosArgument.getColumnPos(context, "from");
            final ColumnPos to = ColumnPosArgument.getColumnPos(context, "to");
            final RegionBounds bounds = RegionBounds.xzOnly(
                    from.x(), from.z(), to.x(), to.z());
            final WorldRegion region = WorldRuntime.get(level).create(
                    new WorldRegion(name(context, "name"), level.dimension(), bounds,
                            true, RegionAttributes.EMPTY, RegionTickSettings.DEFAULT));
            source.sendSuccess(() -> Component.literal(
                    "Created region " + region.describe()
                            + " (XZ columns, no Y range)"), true);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException error) {
            source.sendFailure(Component.literal("Could not create region: " + error.getMessage()));
            return 0;
        }
    }

    private static int createRegion(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final ServerLevel level = source.getLevel();
        try {
            final RegionBounds bounds = new RegionBounds(
                    IntegerArgument.getInteger(context, "west"),
                    IntegerArgument.getInteger(context, "north"),
                    IntegerArgument.getInteger(context, "east"),
                    IntegerArgument.getInteger(context, "south"),
                    IntegerArgument.getInteger(context, "minY"),
                    IntegerArgument.getInteger(context, "maxY"));
            final WorldRegion region = WorldRuntime.get(level).create(
                    new WorldRegion(name(context, "name"), level.dimension(), bounds,
                            true, RegionAttributes.EMPTY, RegionTickSettings.DEFAULT));
            source.sendSuccess(() -> Component.literal("Created region " + region.describe()), true);
            return 1;
        } catch (IllegalArgumentException | IllegalStateException error) {
            source.sendFailure(Component.literal("Could not create region: " + error.getMessage()));
            return 0;
        }
    }

    private static int listRegions(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final WorldRuntime runtime = WorldRuntime.get(source.getLevel());
        final List<WorldRegion> regions = runtime.regions();
        if (regions.isEmpty()) {
            source.sendSuccess(() -> Component.literal(
                    "No regions in " + source.getLevel().dimension().identifier()), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Regions in "
                + source.getLevel().dimension().identifier() + " (" + regions.size() + ")"), false);
        int shown = 0;
        for (WorldRegion region : regions) {
            if (shown++ >= LIST_LIMIT) {
                source.sendSuccess(() -> Component.literal(
                        "... " + (regions.size() - LIST_LIMIT) + " more"), false);
                break;
            }
            source.sendSuccess(() -> Component.literal(
                    "- " + region.name()
                            + " " + region.bounds().describe()
                            + " enabled=" + region.enabled()
                            + " attrs=" + region.attributes().size()), false);
        }
        return regions.size();
    }

    private static int removeRegion(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final String name = name(context, "name");
        final boolean removed = WorldRuntime.get(source.getLevel()).remove(name);
        if (!removed) {
            source.sendFailure(Component.literal("Unknown region: " + name));
            return 0;
        }
        source.sendSuccess(() -> Component.literal("Removed region " + name), true);
        return 1;
    }

    private static int regionInfo(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final WorldRuntime runtime = WorldRuntime.get(source.getLevel());
        final String name = name(context, "name");
        final WorldRegion region = runtime.region(name).orElse(null);
        if (region == null) {
            source.sendFailure(Component.literal("Unknown region: " + name));
            return 0;
        }
        final WorldRuntime.RegionClock clock = runtime.clock(name);
        source.sendSuccess(() -> Component.literal("Region " + region.name()), false);
        source.sendSuccess(() -> Component.literal("  dimension="
                + region.dimension().identifier() + " enabled=" + region.enabled()), false);
        final RegionBounds bounds = region.bounds();
        final String sizeText = bounds.hasYRange()
                ? " size=" + bounds.sizeX() + "x" + bounds.sizeY() + "x" + bounds.sizeZ()
                + " volume=" + bounds.volume()
                : " xz=" + bounds.sizeX() + "x" + bounds.sizeZ()
                + " columns=" + bounds.horizontalArea();
        source.sendSuccess(() -> Component.literal("  bounds=" + bounds.describe()
                + sizeText + " chunks=" + bounds.chunkCount()), false);
        source.sendSuccess(() -> Component.literal("  ticks=interval " + region.tickSettings().intervalTicks()
                + " auto=" + region.tickSettings().autoTick()
                + " random=" + region.tickSettings().randomTicks()
                + " block=" + region.tickSettings().blockTicks()
                + " fluid=" + region.tickSettings().fluidTicks()
                + " blockEntity=" + region.tickSettings().blockEntityTicks()
                + " maxChunks=" + region.tickSettings().maxChunksPerTick()), false);
        source.sendSuccess(() -> Component.literal("  lastTick="
                + (clock.lastTick() == io.mikaple.crythst.api.world.RegionTickSchedule.NEVER
                ? "never" : Long.toString(clock.lastTick()))
                + " chunkCursor=" + clock.chunkCursor()), false);
        source.sendSuccess(() -> Component.literal("  attributes=" + region.attributes().asMap()), false);
        return 1;
    }

    private static int setAttribute(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final WorldRuntime runtime = WorldRuntime.get(source.getLevel());
        final String name = name(context, "name");
        final WorldRegion region = runtime.region(name).orElse(null);
        if (region == null) {
            source.sendFailure(Component.literal("Unknown region: " + name));
            return 0;
        }
        final String key = StringArgument.getString(context, "key");
        final String value = StringArgument.getString(context, "value");
        runtime.setAttributes(name, region.attributes().with(key, value));
        source.sendSuccess(() -> Component.literal(
                "Set " + name + "." + key + "=" + value), true);
        return 1;
    }

    private static int setEnabled(CommandContext<CommandSourceStack> context, boolean enabled) {
        final CommandSourceStack source = context.getSource();
        final String name = name(context, "name");
        if (WorldRuntime.get(source.getLevel()).setEnabled(name, enabled).isEmpty()) {
            source.sendFailure(Component.literal("Unknown region: " + name));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(
                (enabled ? "Enabled " : "Disabled ") + name), true);
        return 1;
    }

    private static int setBlock(CommandContext<CommandSourceStack> context,
                                WorldEditOptions options) {
        final CommandSourceStack source = context.getSource();
        final BlockPos pos = BlockPosArgument.getBlockPos(context, "pos");
        final BlockState state = BlockStateArgument.getBlock(context, "block").getState();
        try {
            final WorldEditResult result = WorldRuntime.get(source.getLevel())
                    .editor(options).set(pos, state);
            source.sendSuccess(() -> Component.literal(
                    "Set " + pos.toShortString() + ": " + result.summary()), true);
            return (int) Math.min(Integer.MAX_VALUE, result.changed());
        } catch (RuntimeException error) {
            source.sendFailure(Component.literal("Set failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int fillDefault(CommandContext<CommandSourceStack> context) {
        return fill(context, FillMode.REPLACE, WorldEditOptions.defaults());
    }

    private static int fillOneToken(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final String token = StringArgument.getString(context, "mode_or_flags");
        final FillMode mode = tryParseMode(token);
        if (mode != null) {
            return fill(context, mode, WorldEditOptions.defaults());
        }
        return fill(context, FillMode.REPLACE, parseOptionsToken(token));
    }

    private static int fillTwoTokens(CommandContext<CommandSourceStack> context)
            throws CommandSyntaxException {
        final FillMode mode = parseModeToken(
                StringArgument.getString(context, "mode_or_flags"));
        return fill(context, mode, parseOptions(context, "flags"));
    }

    private static int fill(CommandContext<CommandSourceStack> context, FillMode mode,
                            WorldEditOptions options) {
        final CommandSourceStack source = context.getSource();
        final RegionBounds bounds = bounds(context, "from", "to");
        final BlockState state = BlockStateArgument.getBlock(context, "block").getState();
        try {
            final WorldEditResult result = WorldRuntime.get(source.getLevel())
                    .editor(options).fill(bounds, state, mode);
            source.sendSuccess(() -> Component.literal(
                    "Filled " + bounds.describe() + " mode=" + mode + ": "
                            + result.summary()), true);
            return (int) Math.min(Integer.MAX_VALUE, result.changed());
        } catch (RuntimeException error) {
            source.sendFailure(Component.literal("Fill failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int cloneRegion(CommandContext<CommandSourceStack> context,
                                   WorldEditOptions options) {
        final CommandSourceStack source = context.getSource();
        final RegionBounds sourceBounds = bounds(context, "from", "to");
        final BlockPos target = BlockPosArgument.getBlockPos(context, "target");
        try {
            final WorldEditResult result = WorldRuntime.get(source.getLevel())
                    .editor(options).clone(sourceBounds, target);
            source.sendSuccess(() -> Component.literal("Cloned " + sourceBounds.describe()
                    + " to " + target.toShortString() + ": " + result.summary()), true);
            return (int) Math.min(Integer.MAX_VALUE, result.changed());
        } catch (RuntimeException error) {
            source.sendFailure(Component.literal("Clone failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int clearRegion(CommandContext<CommandSourceStack> context,
                                   WorldEditOptions options) {
        final CommandSourceStack source = context.getSource();
        final RegionBounds bounds = bounds(context, "from", "to");
        try {
            final WorldEditResult result = WorldRuntime.get(source.getLevel())
                    .editor(options).clear(bounds);
            source.sendSuccess(() -> Component.literal(
                    "Cleared " + bounds.describe() + ": " + result.summary()), true);
            return (int) Math.min(Integer.MAX_VALUE, result.changed());
        } catch (RuntimeException error) {
            source.sendFailure(Component.literal("Clear failed: " + error.getMessage()));
            return 0;
        }
    }

    private static int backend(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        WorldEditBackends.discover();
        final WorldEditBackend active = WorldEditBackends.active();
        source.sendSuccess(() -> Component.literal("World edit backend: " + active.id()
                + " (" + active.description() + ")"), false);
        source.sendSuccess(() -> Component.literal("Fallback active: "
                + WorldEditBackends.isFallback(active)
                + "; installed providers: " + WorldEditBackends.providers().size()), false);
        for (var provider : WorldEditBackends.providers()) {
            source.sendSuccess(() -> Component.literal("  provider " + provider.id()
                    + " priority=" + provider.priority()), false);
        }
        return 1;
    }

    private static int status(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final WorldRuntime runtime = WorldRuntime.get(source.getLevel());
        source.sendSuccess(() -> Component.literal("Crythst world runtime: "
                + runtime.regions().size() + " region(s) in "
                + source.getLevel().dimension().identifier()), false);
        source.sendSuccess(() -> Component.literal(WorldEditBackends.describe()), false);
        return 1;
    }

    private static int listSaves(CommandContext<CommandSourceStack> context) {
        final CommandSourceStack source = context.getSource();
        final MinecraftServer server = source.getServer();
        final List<WorldSaveService.SaveInfo> saves = WorldSaveService.list(server);
        if (saves.isEmpty()) {
            source.sendSuccess(() -> Component.literal("No world saves found next to "
                    + WorldSaveService.savesRoot(server)), false);
            return 0;
        }
        source.sendSuccess(() -> Component.literal("World saves in "
                + WorldSaveService.savesRoot(server) + " (" + saves.size() + ")"), false);
        for (WorldSaveService.SaveInfo save : saves) {
            source.sendSuccess(() -> Component.literal(
                    (save.active() ? "* " : "- ") + save.name()
                            + " size=" + formatBytes(save.sizeBytes())
                            + " modified=" + save.lastModifiedEpochMillis()
                            + (save.active() ? " (running)" : "")), false);
        }
        return saves.size();
    }

    private static int deleteSave(CommandContext<CommandSourceStack> context, boolean confirm) {
        final CommandSourceStack source = context.getSource();
        final String name = name(context, "name");
        final WorldSaveService.DeletionResult result =
                WorldSaveService.delete(source.getServer(), name, confirm);
        if (!result.deleted()) {
            source.sendFailure(Component.literal("Save deletion refused: " + result.message()));
            return 0;
        }
        source.sendSuccess(() -> Component.literal(result.message()), true);
        return 1;
    }

    private static RegionBounds bounds(CommandContext<CommandSourceStack> context,
                                       String fromName, String toName) {
        return RegionBounds.fromCorners(
                BlockPosArgument.getBlockPos(context, fromName),
                BlockPosArgument.getBlockPos(context, toName));
    }

    private static String name(CommandContext<CommandSourceStack> context, String argument) {
        return StringArgument.getString(context, argument);
    }

    private static FillMode tryParseMode(String token) {
        try {
            return FillMode.valueOf(token.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + "B";
        }
        if (bytes < 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1fKiB", bytes / 1024.0);
        }
        if (bytes < 1024L * 1024L * 1024L) {
            return String.format(Locale.ROOT, "%.1fMiB", bytes / (1024.0 * 1024.0));
        }
        return String.format(Locale.ROOT, "%.2fGiB", bytes / (1024.0 * 1024.0 * 1024.0));
    }
}
