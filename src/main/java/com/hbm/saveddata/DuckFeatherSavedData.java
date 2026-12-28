package com.hbm.saveddata;

import java.util.ArrayList;
import java.util.List;

import com.hbm.items.special.ItemDuckFeather;

import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.util.ChatStyle;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

/**
 * Keeps track of the feathers that are on their way back to their owner. This is saved with the world instead of being handled
 * by the dropped item, so that unloaded chunks, thieves, hoppers or the owner being offline can't get in the way.
 */
public class DuckFeatherSavedData extends WorldSavedData {

	public static final String KEY = "hbmDuckFeathers";
	public static final int RETURN_TIME = 10 * 20;

	private final List<Entry> entries = new ArrayList();

	public DuckFeatherSavedData(String name) {
		super(name);
	}

	public static class Entry {
		public String id;
		public String owner;
		public String name;
		public boolean goose;
		public int timer;
	}

	public static DuckFeatherSavedData get() {
		World world = MinecraftServer.getServer().worldServerForDimension(0);
		DuckFeatherSavedData data = (DuckFeatherSavedData) world.mapStorage.loadData(DuckFeatherSavedData.class, KEY);
		if(data == null) {
			data = new DuckFeatherSavedData(KEY);
			world.mapStorage.setData(KEY, data);
		}
		return data;
	}

	public void add(String id, String owner, String name, boolean goose) {
		Entry entry = new Entry();
		entry.id = id;
		entry.owner = owner;
		entry.name = name;
		entry.goose = goose;
		entry.timer = RETURN_TIME;
		entries.add(entry);
		this.markDirty();
	}

	public boolean isPending(String id) {
		for(Entry entry : entries) if(entry.id.equals(id)) return true;
		return false;
	}

	/** The owner picked it up by hand, no need to send it anywhere. Returns false if it's already been sent. */
	public boolean claim(String id) {
		for(int i = 0; i < entries.size(); i++) {
			if(entries.get(i).id.equals(id)) {
				entries.remove(i);
				this.markDirty();
				return true;
			}
		}
		return false;
	}

	public void update() {
		for(int i = entries.size() - 1; i >= 0; i--) {
			Entry entry = entries.get(i);
			if(entry.timer > 0) {
				entry.timer--;
				this.markDirty();
				continue;
			}

			// offline or dead owners get theirs as soon as they're back
			EntityPlayerMP player = MinecraftServer.getServer().getConfigurationManager().func_152612_a(entry.owner);
			if(player == null || !player.isEntityAlive()) continue;

			entries.remove(i);
			this.markDirty();
			deliver(player, entry);
		}
	}

	private static void deliver(EntityPlayerMP player, Entry entry) {
		ItemStack feather = ItemDuckFeather.make(entry.name, entry.owner, entry.goose);

		// creative players with a full inventory would just void it, so check that first
		if(player.inventory.getFirstEmptyStack() >= 0 && player.inventory.addItemStackToInventory(feather)) {
			player.inventoryContainer.detectAndSendChanges();
		} else {
			EntityItem item = new EntityItem(player.worldObj, player.posX, player.posY + 0.5, player.posZ, feather);
			item.motionX = item.motionY = item.motionZ = 0;
			item.func_145797_a(entry.owner); // only the owner may pick this up
			ItemDuckFeather.makeInvulnerable(item);
			player.worldObj.spawnEntityInWorld(item);
		}

		player.worldObj.playSoundAtEntity(player, "random.pop", 0.5F, 1.0F);
		ChatComponentTranslation message = entry.name.isEmpty() ?
				new ChatComponentTranslation(entry.goose ? "chat.duck_feather.returnedGoose" : "chat.duck_feather.returnedUnnamed") :
				new ChatComponentTranslation("chat.duck_feather.returned", entry.name);
		player.addChatMessage(message.setChatStyle(new ChatStyle().setColor(EnumChatFormatting.YELLOW)));
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		entries.clear();
		NBTTagList list = nbt.getTagList("feathers", 10);
		for(int i = 0; i < list.tagCount(); i++) {
			NBTTagCompound tag = list.getCompoundTagAt(i);
			Entry entry = new Entry();
			entry.id = tag.getString("id");
			entry.owner = tag.getString("owner");
			entry.name = tag.getString("name");
			entry.goose = tag.getBoolean("goose");
			entry.timer = tag.getInteger("timer");
			entries.add(entry);
		}
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		NBTTagList list = new NBTTagList();
		for(Entry entry : entries) {
			NBTTagCompound tag = new NBTTagCompound();
			tag.setString("id", entry.id);
			tag.setString("owner", entry.owner);
			tag.setString("name", entry.name);
			tag.setBoolean("goose", entry.goose);
			tag.setInteger("timer", entry.timer);
			list.appendTag(tag);
		}
		nbt.setTag("feathers", list);
	}
}
