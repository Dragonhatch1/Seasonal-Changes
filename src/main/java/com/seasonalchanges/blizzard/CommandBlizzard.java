package com.seasonalchanges.blizzard;

import java.util.List;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.NumberInvalidException;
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
 * <li>/blizzard start [seconds] [speed] [layer ticks]: starts one, holding at full strength for that long with that
 * wind speed and time between snow layers. For a new storm, 0 rolls the length, rolls a speed to suit the length, and
 * takes the layer ticks that go with the speed.</li>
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

        if (args.length >= 1 && args.length <= 4 && args[0].equals("start")) {
            if (!Config.blizzardEnabled) {
                say(sender, "Blizzards are turned off (blizzard.enabled).");
                return;
            }
            if (!Season.isWinter()) {
                say(sender, "Blizzards only happen in winter (season.winter is off).");
                return;
            }
            int seconds = args.length >= 2 ? parseIntBounded(sender, args[1], 0, 86400) : 0;
            float speed = args.length >= 3 ? parseWindSpeed(sender, args[2]) : 0;
            int layerTicks = args.length == 4 ? parseLayerTicks(sender, args[3]) : 0;
            Blizzard.start(world, seconds, speed, layerTicks);
            say(sender, "Blizzard starting.");
            if (layerTicks > 0 && Config.blizzardOverrideLayerInterval) {
                say(sender, "The layer interval override is on, so your layer ticks are not used.");
            }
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

    private static float parseWindSpeed(ICommandSender sender, String text) {
        double speed = parseDouble(sender, text);
        if (speed != 0 && speed < Blizzard.MIN_WIND_SPEED || speed > Blizzard.MAX_WIND_SPEED) {
            throw new NumberInvalidException("commands.seasonalblizzard.speed", text);
        }
        return (float) speed;
    }

    private static int parseLayerTicks(ICommandSender sender, String text) {
        int ticks = parseInt(sender, text);
        if (ticks != 0 && ticks < Blizzard.MIN_LAYER_TICKS || ticks > Blizzard.MAX_LAYER_TICKS) {
            throw new NumberInvalidException("commands.seasonalblizzard.layerTicks", text);
        }
        return ticks;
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
        String direction = DIRECTIONS[(int) Math.round(degrees / 45) % DIRECTIONS.length];
        say(sender, String.format("Wind blowing towards the %s at speed %.1f.", direction, data.windSpeed));
        say(
            sender,
            "A snow layer every " + data.layerTicks()
                + (Config.blizzardOverrideLayerInterval ? " ticks (config override)." : " ticks."));
        say(sender, Blizzard.snowStats());
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(text));
    }
}
