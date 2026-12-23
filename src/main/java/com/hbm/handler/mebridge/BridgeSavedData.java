package com.hbm.handler.mebridge;

import java.util.UUID;

import com.hbm.main.MainRegistry;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

/**
 * The data of one ME Data Bridge (types, counts, unconfirmed blocks, rules), in its own file in the save's data folder
 * like the satellites: it can hold any number of types, far too much for a chunk or the NBT of a dropped item. The
 * block and the item only carry the id. A bridge is bound to the one position it is placed at, so a copied item cannot
 * open the same storage twice. The items themselves are data blocks on the archiver's OC drives.
 */
public class BridgeSavedData extends WorldSavedData {

	public static final String PREFIX = "ntmMEBridge_";

	public final BridgeStorage storage;
	public int priority;
	/** "dim:x:y:z" of the bridge using this data, empty while it is an item */
	public String boundTo = "";
	/** False: the file is there but could not be read. The bridge stays offline and the file is never overwritten. */
	private boolean readable;
	private boolean reported;

	public BridgeSavedData(String name) {
		super(name);
		this.storage = new BridgeStorage(name.startsWith(PREFIX) ? name.substring(PREFIX.length()) : name);
	}

	public static String newId() {
		return UUID.randomUUID().toString();
	}

	/** The data with this id, created if it does not exist. Server side only. */
	public static BridgeSavedData get(String id) {
		World overworld = MinecraftServer.getServer().worldServerForDimension(0);
		String name = PREFIX + id;
		BridgeSavedData data = (BridgeSavedData) overworld.mapStorage.loadData(BridgeSavedData.class, name);
		if(data == null) {
			data = new BridgeSavedData(name);
			data.readable = true;
			overworld.mapStorage.setData(name, data);
			data.markDirty();
		} else if(!data.readable && !data.reported) {
			data.reported = true;
			MainRegistry.logger.error("The ME Data Bridge file data/" + name + ".dat is damaged. The bridge stays offline, restore the file from a backup and restart.");
		}
		return data;
	}

	public boolean isReadable() {
		return readable;
	}

	@Override
	public boolean isDirty() {
		return readable && super.isDirty();
	}

	public static String pos(World world, int x, int y, int z) {
		return world.provider.dimensionId + ":" + x + ":" + y + ":" + z;
	}

	/** Clears everything, for a bridge that drops as a plain block */
	public void reset() {
		storage.readFromNBT(new NBTTagCompound());
		priority = 0;
		markDirty();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		storage.readFromNBT(nbt.getCompoundTag("bridge"));
		priority = nbt.getInteger("priority");
		boundTo = nbt.getString("boundTo");
		readable = true;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		NBTTagCompound bridge = new NBTTagCompound();
		storage.writeToNBT(bridge);
		nbt.setTag("bridge", bridge);
		nbt.setInteger("priority", priority);
		nbt.setString("boundTo", boundTo);
	}
}
