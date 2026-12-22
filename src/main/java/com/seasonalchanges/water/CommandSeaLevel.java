package com.seasonalchanges.water;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;

import com.seasonalchanges.Config;

/**
 * Shows and changes the shared sea level, for testing it without waiting on real rain:
 * <ul>
 * <li>/sealevel: the level, how fast it moves, and what it means around you</li>
 * <li>/sealevel set &lt;blocks&gt;: jumps straight to a level</li>
 * <li>/sealevel rise &lt;blocks&gt; [seconds]: rises (or, negative, falls) gradually</li>
 * <li>/sealevel speed &lt;multiplier&gt;: makes rain raise it faster</li>
 * </ul>
 */
public class CommandSeaLevel extends CommandBase {

    private static final int UNITS = VanillaWater.MAX_UNITS;
    private static final int LOOK_RADIUS = 64;

    @Override
    public String getCommandName() {
        return "sealevel";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "commands.seasonalsealevel.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "set", "rise", "speed") : null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        World world = sender.getEntityWorld();
        if (!SeaLevel.active(world)) {
            say(sender, "No shared sea level here. It needs sea.enabled and the overworld.");
            return;
        }
        if (args.length == 0) {
            report(sender, world);
            return;
        }

        String action = args[0];
        if (action.equals("set") && args.length == 2) {
            int units = toUnits(parseDoubleBounded(sender, args[1], -Config.seaMaxDropBlocks, Config.seaMaxRiseBlocks));
            int target = SeaLevel.change(world, units - SeaLevel.level(world), 0);
            say(
                sender,
                "Sea level set to " + signed(target) + " blocks. Loaded oceans catch up over the next moments.");
        } else if (action.equals("rise") && (args.length == 2 || args.length == 3)) {
            int units = toUnits(parseDoubleBounded(sender, args[1], -64, 64));
            double seconds = args.length == 3 ? parseDoubleBounded(sender, args[2], 0, 86400) : 0;
            int target = SeaLevel.change(world, units, seconds);
            say(
                sender,
                (seconds > 0 ? "Sea level moving to " + signed(target) + " blocks over " + (int) seconds + " s."
                    : "Sea level now " + signed(target) + " blocks."));
        } else if (action.equals("speed") && args.length == 2) {
            double speed = parseDoubleBounded(sender, args[1], 0, 100000);
            SeaLevel.setSpeed(world, speed);
            say(
                sender,
                String.format(
                    "Rain now raises the sea %sx as fast: 1/8 block per %.1f s of rain. Not saved; resets on restart.",
                    trim(speed),
                    speed > 0 ? Config.seaSecondsPerLevel / speed : Double.POSITIVE_INFINITY));
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    private void report(ICommandSender sender, World world) {
        int level = SeaLevel.level(world);
        int surface = SeaLevel.surfaceUnits(Config.seaSurfaceY, level);
        int normal = SeaLevel.surfaceUnits(Config.seaSurfaceY, 0);

        say(
            sender,
            String.format(
                "Sea level: %s blocks from normal (range -%d to +%d). Surface at y=%.3f, normally y=%d.",
                signed(level),
                Config.seaMaxDropBlocks,
                Config.seaMaxRiseBlocks,
                surface / (double) UNITS,
                normal / UNITS));

        double speed = SeaLevel.speed(world);
        say(
            sender,
            Config.rainEnabled ? String.format(
                "Rain raises it 1/8 block per %.1f s of rain (speed %sx). Raining now: %s.",
                speed > 0 ? Config.seaSecondsPerLevel / speed : Double.POSITIVE_INFINITY,
                trim(speed),
                world.isRaining() ? "yes" : "no") : "Rain and runoff do not change it (rain.enabled is off).");

        double left = SeaLevel.secondsLeft(world);
        if (left >= 0) {
            say(
                sender,
                String.format("Moving to %s blocks, %.0f s to go.", signed(SeaLevel.changeTarget(world)), left));
        }
        say(
            sender,
            "Loaded chunks still catching up: " + SeaLevel.dueChunks(world)
                + " of "
                + SeaLevel.loadedChunks(world)
                + ".");

        double feet = sender instanceof EntityPlayer ? ((EntityPlayer) sender).posY
            : sender.getPlayerCoordinates().posY;
        double gap = feet - surface / (double) UNITS;
        say(
            sender,
            String.format(
                "You stand at y=%.2f: %.2f blocks %s the sea surface.",
                feet,
                Math.abs(gap),
                gap >= 0 ? "above" : "below"));

        lowLand(sender, world, surface, normal);
        say(sender, SeaLevel.lakeReport(world));
        say(sender, SeaLevel.joinReport(world));
        if (Config.rainEnabled && SeaLevel.level(world) < SeaLevel.runoffCeiling()
            && Config.seaRunoffUnitsPerLevel > 0) {
            say(
                sender,
                "Runoff: " + SeaLevel.bankedRunoff(world)
                    + " of "
                    + Config.seaRunoffUnitsPerLevel
                    + " towards the next 1/8 block.");
        }
    }

    /**
     * Counts the land near the sender whose ground lies below the sea surface, and the sea floor a lowered sea has
     * uncovered.
     */
    private void lowLand(ICommandSender sender, World world, int surface, int normal) {
        ChunkCoordinates centre = sender.getPlayerCoordinates();
        int land = 0;
        int below = 0;
        int belowNormal = 0;
        int uncovered = 0;

        for (int x = centre.posX - LOOK_RADIUS; x <= centre.posX + LOOK_RADIUS; x++) {
            for (int z = centre.posZ - LOOK_RADIUS; z <= centre.posZ + LOOK_RADIUS; z++) {
                if (!world.getChunkProvider()
                    .chunkExists(x >> 4, z >> 4)) continue;
                Chunk chunk = world.getChunkFromBlockCoords(x, z);
                boolean sea = SeaLevel
                    .isSeaBiome(chunk.getBiomeGenForWorldCoords(x & 15, z & 15, world.getWorldChunkManager()));

                // The ground: below any water standing on it.
                int y = chunk.getPrecipitationHeight(x & 15, z & 15);
                while (y > 0 && VanillaWaterGrid.isVanillaWater(chunk.getBlock(x & 15, y - 1, z & 15))) y--;

                if (sea) {
                    if (y * UNITS >= surface && y * UNITS < normal) uncovered++;
                    continue;
                }
                land++;
                if (y * UNITS < surface) below++;
                if (y * UNITS < normal) belowNormal++;
            }
        }
        say(
            sender,
            String.format(
                "Within %d blocks: %d of %d land columns lie below the sea surface (%d of them only because the sea rose). They flood if water can reach them.",
                LOOK_RADIUS,
                below,
                land,
                Math.max(0, below - belowNormal)));
        if (surface < normal) {
            say(
                sender,
                String.format(
                    "The lowered sea has uncovered %d columns of sea floor within %d blocks. Rivers draining into it fall too.",
                    uncovered,
                    LOOK_RADIUS));
        }
    }

    /** Units as blocks with a sign, such as "+3", "-1 2/8" or "0". */
    private static String signed(int units) {
        return (units > 0 ? "+" : "") + SeaLevel.describe(units);
    }

    private static int toUnits(double blocks) {
        return (int) Math.round(blocks * UNITS);
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(text));
    }
}
