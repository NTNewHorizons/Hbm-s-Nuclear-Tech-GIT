package com.hbm.handler;

import java.util.List;

import com.hbm.items.special.ItemDuckFeather;

import net.minecraft.entity.effect.EntityLightningBolt;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.play.server.S2CPacketSpawnGlobalEntity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;

/** The rite of the goose only works for those who have paid Quackos for it */
public class GooseRiteHandler {

	private static final String KEY_OFFERED = "hbmGooseOffering";
	private static final String KEY_WARNED = "hbmGooseWarned";
	/** 5 minutes, per player */
	public static final int WARN_COOLDOWN = 5 * 60 * 20;

	public static void setOffered(EntityPlayer player) {
		getData(player).setBoolean(KEY_OFFERED, true);
	}

	public static boolean hasOffered(EntityPlayer player) {
		return getData(player).getBoolean(KEY_OFFERED);
	}

	/** Returns true if this is the rite of the goose and nobody around has made the offering */
	public static boolean isDenied(ItemStack output, List<EntityPlayer> players) {
		if(output == null || !ItemDuckFeather.isGoose(output)) return false;
		for(EntityPlayer player : players) if(hasOffered(player)) return false;
		return true;
	}

	/** One bolt and one message, then nothing at all until the cooldown is over */
	public static void warn(World world, int x, int y, int z, List<EntityPlayer> players) {
		long time = world.getTotalWorldTime();
		boolean strike = false;

		for(EntityPlayer player : players) {
			NBTTagCompound data = getData(player);
			long passed = time - data.getLong(KEY_WARNED);
			if(data.hasKey(KEY_WARNED) && passed >= 0 && passed < WARN_COOLDOWN) continue;

			data.setLong(KEY_WARNED, time);
			player.addChatMessage(new ChatComponentTranslation("chat.quackos.noOffering").setChatStyle(new ChatStyle().setColor(EnumChatFormatting.RED)));
			strike = true;
		}

		if(strike) strike(world, x + 0.5D, y + 1D, z + 0.5D);
	}

	/** The bolt is only sent to the clients and never spawned, so it can't ignite or hurt anything. Created below the world since the constructor starts fires too. */
	private static void strike(World world, double x, double y, double z) {
		EntityLightningBolt bolt = new EntityLightningBolt(world, x, -100D, z);
		bolt.setPosition(x, y, z);
		MinecraftServer.getServer().getConfigurationManager().sendToAllNear(x, y, z, 512D, world.provider.dimensionId, new S2CPacketSpawnGlobalEntity(bolt));
		world.playSoundEffect(x, y, z, "ambient.weather.thunder", 10000F, 0.8F + world.rand.nextFloat() * 0.2F);
		world.playSoundEffect(x, y, z, "random.explode", 2F, 0.5F + world.rand.nextFloat() * 0.2F);
	}

	/** Sticks around after death */
	private static NBTTagCompound getData(EntityPlayer player) {
		NBTTagCompound data = player.getEntityData();
		if(!data.hasKey(EntityPlayer.PERSISTED_NBT_TAG)) data.setTag(EntityPlayer.PERSISTED_NBT_TAG, new NBTTagCompound());
		return data.getCompoundTag(EntityPlayer.PERSISTED_NBT_TAG);
	}
}
