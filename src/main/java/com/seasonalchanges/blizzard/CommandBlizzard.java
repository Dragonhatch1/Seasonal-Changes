package com.seasonalchanges.blizzard;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentText;
import net.minecraft.world.World;

import com.seasonalchanges.Config;
import com.seasonalchanges.Season;

/**
 * Starts, stops and shows the blizzard:
 * <ul>
 * <li>/blizzard start [seconds]: starts one, holding at full strength for that long</li>
 * <li>/blizzard stop: fades it out</li>
 * <li>/blizzard status: phase, strength, time left and wind</li>
 * </ul>
 */
public class CommandBlizzard extends CommandBase {

    private static final String[] DIRECTIONS = { "east", "south-east", "south", "south-west", "west", "north-west",
        "north", "north-east" };

    @Override
    public String getCommandName() {
        return "blizzard";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "commands.seasonalblizzard.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "start", "stop", "status") : null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        // The blizzard belongs to the overworld, wherever the command comes from.
        World world = MinecraftServer.getServer()
            .worldServerForDimension(0);

        if (args.length >= 1 && args.length <= 2 && args[0].equals("start")) {
            if (!Config.blizzardEnabled) {
                say(sender, "Blizzards are turned off (blizzard.enabled).");
                return;
            }
            if (!Season.isWinter()) {
                say(sender, "Blizzards only happen in winter (season.winter is off).");
                return;
            }
            int seconds = args.length == 2 ? parseIntBounded(sender, args[1], 1, 86400) : 0;
            Blizzard.start(world, seconds);
            say(sender, "Blizzard starting.");
        } else if (args.length == 1 && args[0].equals("stop")) {
            if (!Blizzard.data(world).cycle.active()) {
                say(sender, "There is no blizzard.");
                return;
            }
            Blizzard.stop(world);
            say(sender, "Blizzard fading. Snow or rain carries on until the weather changes.");
        } else if (args.length == 1 && args[0].equals("status")) {
            report(sender, world);
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    private void report(ICommandSender sender, World world) {
        if (sender instanceof EntityPlayer) {
            say(sender, "Your cold: " + Math.round(ColdExposure.meter((EntityPlayer) sender)) + " of 100.");
        }
        Blizzard.Data data = Blizzard.data(world);
        BlizzardCycle cycle = data.cycle;
        if (!cycle.active()) {
            say(sender, Config.blizzardEnabled ? "No blizzard." : "Blizzards are turned off (blizzard.enabled).");
            return;
        }
        say(
            sender,
            String.format(
                "Blizzard: %s at %d%% strength. %d s left in this phase, %d s in all.",
                cycle.phase()
                    .name()
                    .toLowerCase(java.util.Locale.ROOT),
                Math.round(cycle.intensity() * 100),
                (cycle.ticksLeft() + 19) / 20,
                (cycle.totalTicksLeft() + 19) / 20));
        double degrees = (Math.toDegrees(data.windAngle) % 360 + 360) % 360;
        say(sender, "Wind blowing towards the " + DIRECTIONS[(int) Math.round(degrees / 45) % DIRECTIONS.length] + ".");
        say(sender, Blizzard.snowStats());
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(text));
    }
}
