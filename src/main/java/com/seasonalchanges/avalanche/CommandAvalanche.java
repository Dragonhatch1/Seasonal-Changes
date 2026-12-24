package com.seasonalchanges.avalanche;

import java.util.List;
import java.util.Locale;

import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldServer;

/**
 * Shows how avalanches see the world:
 * <ul>
 * <li>/avalanche check: the score of the slope where the player stands, and what went into it</li>
 * <li>/avalanche trigger: lets go the most unstable slope nearby</li>
 * <li>/avalanche stop: brings all slides to rest at once</li>
 * <li>/avalanche status: what is moving, where the snow went and what it cost</li>
 * </ul>
 */
public class CommandAvalanche extends CommandBase {

    @Override
    public String getCommandName() {
        return "avalanche";
    }

    @Override
    public String getCommandUsage(ICommandSender sender) {
        return "commands.seasonalavalanche.usage";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    @SuppressWarnings("rawtypes")
    public List addTabCompletionOptions(ICommandSender sender, String[] args) {
        return args.length == 1 ? getListOfStringsMatchingLastWord(args, "check", "trigger", "stop", "status") : null;
    }

    @Override
    public void processCommand(ICommandSender sender, String[] args) {
        String action = args.length == 1 ? args[0] : "";
        if (action.equals("check")) {
            check(getCommandSenderAsPlayer(sender));
        } else if (action.equals("trigger")) {
            trigger(getCommandSenderAsPlayer(sender));
        } else if (action.equals("stop")) {
            int stopped = Avalanches.stop();
            say(sender, stopped == 0 ? "There is no avalanche." : "Brought " + stopped + " to rest.");
        } else if (action.equals("status")) {
            for (String line : Avalanches.status()) say(sender, line);
        } else {
            throw new WrongUsageException(getCommandUsage(sender));
        }
    }

    private static void trigger(EntityPlayerMP player) {
        if (player.dimension != 0) {
            say(player, "Avalanches only happen in the overworld.");
            return;
        }
        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        say(player, Avalanches.trigger((WorldServer) player.worldObj, x, z, player));
    }

    private static void check(EntityPlayerMP player) {
        if (player.dimension != 0) {
            say(player, "Avalanches only happen in the overworld.");
            return;
        }
        int x = MathHelper.floor_double(player.posX);
        int z = MathHelper.floor_double(player.posZ);
        WorldSnowGround ground = new WorldSnowGround(player.worldObj);
        int height = ground.ground(x, z);
        if (height == SnowGround.WALL) {
            say(player, "There is no ground here.");
            return;
        }
        SlopeRisk.Risk risk = SlopeRisk.assess(ground, x, z);
        int trunks = ground.trunksNear(x, z, SlopeRisk.TREE_RADIUS);
        // The score leaves the trees out where it is 0 without them; the figures here never do.
        float anchor = SlopeRisk.anchor(trunks);

        say(player, String.format(Locale.ROOT, "Avalanche risk %.2f (ground at y %d).", risk.score, height));
        say(
            player,
            String.format(
                Locale.ROOT,
                "Slope %.2f: falls %.1f blocks over 8. Load %.2f: %.1f snow layers on average.",
                risk.steep,
                risk.drop,
                risk.load,
                risk.snow));
        say(player, String.format(Locale.ROOT, "Trees %.2f: %d trunk columns within 4 blocks.", anchor, trunks));
    }

    private static void say(ICommandSender sender, String text) {
        sender.addChatMessage(new ChatComponentText(text));
    }
}
