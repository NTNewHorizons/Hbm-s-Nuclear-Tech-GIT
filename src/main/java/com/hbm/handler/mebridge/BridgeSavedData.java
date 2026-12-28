package com.hbm.handler.mebridge;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

import com.hbm.main.MainRegistry;

import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraft.world.storage.MapStorage;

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
	/** AE2 player id of whoever let programs set the rules and the priority, -1 if unknown */
	public int policyBy = -1;
	/** AE2 player id of the owner of the secured network that was approved on, -1 if it was not secured */
	public int policyNetwork = -1;
	/** "dim:x:y:z" of the bridge using this data, empty while it is an item */
	public String boundTo = "";
	/** False: the file is there but could not be read. The bridge stays offline and the file is never overwritten. */
	private boolean readable;
	private boolean reported;
	/** There is a file with this data, empty data without one is not written */
	private boolean saved;

	/** Empty data nobody uses any more, deleted with the next save (not before: after a crash the bridge may be back) */
	private static final List<BridgeSavedData> discarded = new ArrayList<>();
	/** Lower case only: on Windows two spellings of an id would be the same file */
	private static final Pattern ID = Pattern.compile("[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}");

	public BridgeSavedData(String name) {
		super(name);
		this.storage = new BridgeStorage(name.startsWith(PREFIX) ? name.substring(PREFIX.length()) : name);
	}

	public static String newId() {
		return UUID.randomUUID().toString();
	}

	/** The id is part of a file name and items carry it, so anything else than what newId() makes is refused */
	public static boolean isValidId(String id) {
		return id != null && ID.matcher(id).matches();
	}

	/** The data with this id, created if it does not exist. Server thread only. */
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
		discarded.remove(data);
		return data;
	}

	public boolean isReadable() {
		return readable;
	}

	/** Changes from the OC thread only set the storage's flag */
	@Override
	public boolean isDirty() {
		return readable && (super.isDirty() || storage.dirty) && (saved || !isPristine());
	}

	/** Nothing in it that is worth keeping */
	public boolean isPristine() {
		return readable && storage.isPristine() && priority == 0;
	}

	public static String pos(World world, int x, int y, int z) {
		return world.provider.dimensionId + ":" + x + ":" + y + ":" + z;
	}

	/** Clears everything, for a bridge that drops as a plain block. The next save deletes the file. */
	public void discard() {
		storage.readFromNBT(new NBTTagCompound());
		if(!discarded.contains(this)) discarded.add(this);
	}

	/** After the overworld was saved */
	public static void deleteDiscarded(World overworld) {
		MapStorage maps = overworld.mapStorage;
		for(BridgeSavedData data : discarded) {
			if(maps.loadedDataMap.get(data.mapName) != data) continue;
			maps.loadedDataMap.remove(data.mapName);
			maps.loadedDataList.remove(data);
			File file = overworld.getSaveHandler().getMapFileFromName(data.mapName);
			if(file != null && file.exists() && !file.delete()) MainRegistry.logger.warn("Could not delete the empty ME Data Bridge file " + file);
		}
		discarded.clear();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		storage.readFromNBT(nbt.getCompoundTag("bridge"));
		priority = nbt.getInteger("priority");
		policyBy = nbt.hasKey("policyBy") ? nbt.getInteger("policyBy") : -1;
		policyNetwork = nbt.hasKey("policyNetwork") ? nbt.getInteger("policyNetwork") : -1;
		boundTo = nbt.getString("boundTo");
		readable = true;
		saved = true;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		saved = true;
		NBTTagCompound bridge = new NBTTagCompound();
		storage.writeToNBT(bridge);
		nbt.setTag("bridge", bridge);
		nbt.setInteger("priority", priority);
		nbt.setInteger("policyBy", policyBy);
		nbt.setInteger("policyNetwork", policyNetwork);
		nbt.setString("boundTo", boundTo);
	}
}
