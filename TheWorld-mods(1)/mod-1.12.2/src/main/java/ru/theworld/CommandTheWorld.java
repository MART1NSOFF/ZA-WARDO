package ru.theworld;

import net.minecraft.command.CommandBase;
import net.minecraft.command.CommandException;
import net.minecraft.command.ICommandSender;
import net.minecraft.command.WrongUsageException;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.text.TextComponentString;

public class CommandTheWorld extends CommandBase {
    @Override
    public String getName() {
        return "theworld";
    }

    @Override
    public String getUsage(ICommandSender sender) {
        return "/theworld <1|2|3>";
    }

    @Override
    public int getRequiredPermissionLevel() {
        return 2;
    }

    @Override
    public void execute(MinecraftServer server, ICommandSender sender, String[] args) throws CommandException {
        if (args.length != 1) {
            throw new WrongUsageException(getUsage(sender));
        }
        EntityPlayerMP player = getCommandSenderAsPlayer(sender);
        TimeStop.setLevel(player, parseInt(args[0], 1, 3));
        sender.sendMessage(new TextComponentString("The World: " + TimeStop.seconds(player) + " с остановки"));
    }
}
