package com.seasonalchanges.water;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.ChunkCoordinates;
import net.minecraft.world.World;

import com.seasonalchanges.Config;

/** Debug command that adds or removes water on the exposed surface around the sender. */
public class CommandWater extends CommandBase {

    @Override
    public String getCommandName() {
        return "water";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "commands.seasonalwater.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "add", "remove", "stats") : null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        if (args.length == 1 && args[0].equals("stats")) {
            String stats = Config.cellularWater ? CellularWater.stats(sender.getEntityWorld())
                : "Stats need the cellular water engine";
            for (String line : stats.split("\n")) sender.addChatMessage(new ChatComponentText(line));
            return;
        }
        if (args.length < 2 || args.length > 3 || !(args[0].equals("add") || args[0].equals("remove"))) {
            throw new WrongUsageException(getCommandUsage(sender));
        }
        boolean add = args[0].equals("add");
        int radius = parseIntBounded(sender, args[1], 0, 32);
        int units = args.length == 3 ? parseIntBounded(sender, args[2], 1, 64) : 1;

        World world = sender.getEntityWorld();
        ChunkCoordinates centre = sender.getPlayerCoordinates();
        WaterGrid grid = new VanillaWaterGrid(world);
        int changed = 0;

        for (int x = centre.posX - radius; x <= centre.posX + radius; x++) {
            for (int z = centre.posZ - radius; z <= centre.posZ + radius; z++) {
                changed += add ? rain(world, grid, x, z, units) : evaporate(world, grid, x, z, units);
            }
        }
        sender.addChatMessage(new ChatComponentText((add ? "Added " : "Removed ") + changed + " units of water"));
    }

    /** Highest non-air block in the column, or -1. */
    private int surface(World world, int x, int z) {
        for (int y = world.getHeight() - 1; y >= 0; y--) {
            if (!world.isAirBlock(x, y, z)) return y;
        }
        return -1;
    }

    private int rain(World world, WaterGrid grid, int x, int z, int units) {
        int y = surface(world, x, z);
        if (y < 0) return 0;
        // Solid ground: the water lands on top of it.
        if (grid.amount(x, y, z) < 0) y++;

        return WaterFlow.pour(grid, x, y, z, units, VanillaWater.MAX_UNITS);
    }

    private int evaporate(World world, WaterGrid grid, int x, int z, int units) {
        int y = surface(world, x, z);
        int removed = 0;
        while (y >= 0 && removed < units && VanillaWaterGrid.isVanillaWater(world.getBlock(x, y, z))) {
            int current = grid.amount(x, y, z);
            int moved = Math.min(units - removed, current);
            grid.setAmount(x, y, z, current - moved);
            removed += moved;
            y--;
        }
        return removed;
    }
}
