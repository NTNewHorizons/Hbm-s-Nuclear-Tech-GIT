package com.hbm.commands;

import com.hbm.config.GeneralConfig;
import com.hbm.handler.threading.PacketThreading;
import com.hbm.main.MainRegistry;
import com.hbm.util.BobMathUtil;
import net.minecraft.command.CommandBase;
import net.minecraft.command.ICommandSender;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.EnumChatFormatting;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.util.concurrent.TimeUnit;

import static com.hbm.handler.threading.PacketThreading.totalCnt;
import net.minecraft.util.ChatComponentTranslation;

public class CommandPacketInfo extends CommandBase {
	@Override
	public String getCommandName() {
		return "ntmpackets";
	}

	@Override
	public String getCommandUsage(ICommandSender sender) {
		return EnumChatFormatting.RED + "/ntmpackets [info/resetState/toggleThreadingStatus/forceLock/forceUnlock]";
	}

	@Override
	public void processCommand(ICommandSender sender, String[] args) {

		if (args.length > 0) {
			switch (args[0]) {
				case "resetState":
					PacketThreading.hasTriggered = false;
					PacketThreading.clearCnt = 0;
					return;
				case "toggleThreadingStatus":
					GeneralConfig.enablePacketThreading = !GeneralConfig.enablePacketThreading; // Force toggle.
					PacketThreading.init(); // Reinit threads.
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.sending", GeneralConfig.enablePacketThreading).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.GREEN)));
					return;
				case "forceLock":
					PacketThreading.lock.lock(); // oh my fucking god never do this please unless you really have to
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.lockWarning").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.RED)));
					MainRegistry.logger.error("Packet thread lock acquired by {}, this may freeze the main thread!", sender.getCommandSenderName());
					return;
				case "forceUnlock":
					PacketThreading.lock.unlock();
					MainRegistry.logger.warn("Packet thread lock released by {}.", sender.getCommandSenderName());
					return;
				case "info":
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.header").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.GOLD)));

					if (PacketThreading.isTriggered() && GeneralConfig.enablePacketThreading)
						sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadingError").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.RED)));
					else if (GeneralConfig.enablePacketThreading)
						sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadingActive").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.GREEN)));
					else
						sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadingInactive").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.RED)));

					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.pool").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadsTotal", PacketThreading.threadPool.getPoolSize()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadsCore", PacketThreading.threadPool.getCorePoolSize()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadsIdle", (PacketThreading.threadPool.getPoolSize() - PacketThreading.threadPool.getActiveCount())).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadsMax", PacketThreading.threadPool.getMaximumPoolSize()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));

					for (ThreadInfo thread : ManagementFactory.getThreadMXBean().dumpAllThreads(false, false))
						if (thread.getThreadName().startsWith(PacketThreading.threadPrefix)) {
							sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadName", thread.getThreadName()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.GOLD)));
							sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadId", thread.getThreadId()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
							sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.threadState", thread.getThreadState()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
							sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.lockedBy", (thread.getLockOwnerName() == null ? new ChatComponentTranslation("commands.packet_info.none") : thread.getLockName())).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
						}

					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.info").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.GOLD)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.amountTotal", totalCnt).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.amountRemaining", PacketThreading.threadPool.getQueue().size()).setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));

					if (totalCnt != 0)
						sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.pending", BobMathUtil.roundDecimal(((double) PacketThreading.threadPool.getQueue().size() / totalCnt) * 100, 2) + "%").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));

					sender.addChatMessage(new ChatComponentTranslation("commands.packet_info.waitTime", BobMathUtil.roundDecimal(TimeUnit.MILLISECONDS.convert(PacketThreading.nanoTimeWaited, TimeUnit.NANOSECONDS), 4) + "ms").setChatStyle(new net.minecraft.util.ChatStyle().setColor(EnumChatFormatting.YELLOW)));
					return;
			}
		}
		sender.addChatMessage(new ChatComponentText(getCommandUsage(sender)));
	}
}
