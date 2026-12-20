package com.hbm.tileentity.machine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.hbm.blocks.ModBlocks;
import com.hbm.handler.CompatHandler;
import com.hbm.handler.mebridge.BridgeMEInventory;
import com.hbm.handler.mebridge.BridgeStorage;
import com.hbm.handler.mebridge.BridgeStorage.LogEntry;
import com.hbm.handler.mebridge.BridgeStorage.Request;
import com.hbm.handler.mebridge.BridgeStorage.Rule;
import com.hbm.handler.mebridge.BridgeStorage.TypeEntry;

import appeng.api.AEApi;
import appeng.api.networking.GridFlags;
import appeng.api.networking.GridNotification;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkPowerIdleChange;
import appeng.api.networking.security.MachineSource;
import appeng.api.networking.storage.IStorageGrid;
import appeng.api.storage.ICellContainer;
import appeng.api.storage.IMEInventory;
import appeng.api.storage.IMEInventoryHandler;
import appeng.api.storage.StorageChannel;
import appeng.api.storage.data.IAEItemStack;
import appeng.api.util.AECableType;
import appeng.api.util.AEColor;
import appeng.api.util.DimensionalCoord;
import cpw.mods.fml.common.Optional;
import li.cil.oc.api.machine.Arguments;
import li.cil.oc.api.machine.Callback;
import li.cil.oc.api.machine.Context;
import li.cil.oc.api.network.SimpleComponent;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * ME Data Bridge: an AE2 storage provider whose patterns live on OpenComputers drives, managed by a Lua archiver.
 * See {@link BridgeStorage} for the rules. Tier (block metadata 0-2) sets the index size and the hot cache.
 */
@Optional.InterfaceList({
	@Optional.Interface(iface = "appeng.api.storage.ICellContainer", modid = "appliedenergistics2"),
	@Optional.Interface(iface = "li.cil.oc.api.network.SimpleComponent", modid = "OpenComputers")
})
public class TileEntityMEBridge extends TileEntity implements ICellContainer, SimpleComponent, CompatHandler.OCComponent {

	public static final int[] MAX_TYPES = {1_024, 8_192, 65_536};
	public static final int[] CACHE_BYTES = {64 * 1024, 256 * 1024, 1024 * 1024};

	private static final boolean AE2_LOADED = cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2");
	private static final boolean OC_LOADED = cpw.mods.fml.common.Loader.isModLoaded("OpenComputers");

	public BridgeStorage storage;
	public int priority;
	private int tier = -1;

	private Object node; // IGridNode, kept as Object so the class loads without AE2
	private Object gridBlock;
	private Object inventory;
	private final List<Object[]> corrections = new ArrayList<>(); // {ItemStack, Long delta}
	private int lastPowerBucket = -1;
	/** Set from the OC thread, the cell array update is posted on the server thread */
	private volatile boolean cellsChanged;
	/** Set from the OC thread, markDirty() happens on the server thread */
	private volatile boolean dirtyFromOC;
	private boolean wasActive;

	public TileEntityMEBridge() { }

	public int getTier() {
		if(tier < 0) tier = worldObj != null ? Math.max(0, Math.min(2, this.getBlockMetadata())) : 0;
		return tier;
	}

	public BridgeStorage getStorage() {
		if(storage == null) storage = new BridgeStorage(MAX_TYPES[getTier()], CACHE_BYTES[getTier()]);
		if(storage.listener == null && OC_LOADED) storage.listener = this::signalSubscribers;
		return storage;
	}

	/*
	 * OC signals: computers that call pull() or setTrigger() get "me_request" (kind, id) and "me_trigger" (id, count)
	 */

	private final java.util.Set<Object> subscribers = java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());

	@Optional.Method(modid = "OpenComputers")
	private void subscribe(Context context) {
		subscribers.add(context);
	}

	private void signalSubscribers(Request r) {
		if(OC_LOADED) signalOC(r);
	}

	@Optional.Method(modid = "OpenComputers")
	private void signalOC(Request r) {
		synchronized(subscribers) {
			java.util.Iterator<Object> it = subscribers.iterator();
			while(it.hasNext()) {
				Context ctx = (Context) it.next();
				if(!ctx.isRunning()) { it.remove(); continue; }
				if(r.kind.equals("trigger")) ctx.signal("me_trigger", r.id, Long.parseLong(r.extra));
				else ctx.signal("me_request", r.kind, r.id);
			}
		}
	}

	// operations per second, sampled every second
	private long lastOps;
	private double opsPerSecond;

	@Override
	public void validate() {
		super.validate();
		getStorage();
	}

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;
		getStorage();
		storage.tick(worldObj); // pattern generation and request leases, server thread only
		if(storage.dirty || dirtyFromOC) {
			storage.dirty = false;
			dirtyFromOC = false;
			this.markDirty();
		}
		if(worldObj.getTotalWorldTime() % 20 == 0) {
			opsPerSecond = storage.ops - lastOps;
			lastOps = storage.ops;
		}
		if(AE2_LOADED) updateAE2();
	}

	/** The network counted voided items as stored, post a correction next tick */
	public synchronized void queueCorrection(ItemStack stack, long delta) {
		corrections.add(new Object[] {stack.copy(), delta});
	}

	/*
	 * AE2
	 */

	@Optional.Method(modid = "appliedenergistics2")
	private void updateAE2() {
		if(node == null) {
			gridBlock = new BridgeGridBlock();
			node = AEApi.instance().createGridNode((IGridBlock) gridBlock);
			((IGridNode) node).updateState();
		}
		IGridNode n = (IGridNode) node;
		IGrid grid = n.getGrid();
		if(grid == null) return;

		List<Object[]> todo;
		synchronized(this) {
			todo = new ArrayList<>(corrections);
			corrections.clear();
		}
		if(!todo.isEmpty()) {
			List<IAEItemStack> changes = new ArrayList<>();
			for(Object[] c : todo) {
				IAEItemStack s = AEApi.instance().storage().createItemStack((ItemStack) c[0]);
				if(s == null) continue;
				s.setStackSize((Long) c[1]);
				changes.add(s);
			}
			IStorageGrid sg = grid.getCache(IStorageGrid.class);
			if(sg != null) sg.postAlterationOfStoredItems(StorageChannel.ITEMS, changes, new MachineSource(this));
		}

		// AE2 decides whether a storage provider counts when the cell array is updated: tell it whenever the node
		// becomes active or inactive (booting network, channel assigned or lost), like the ME drive does
		boolean active = n.isActive();
		if(active != wasActive) {
			wasActive = active;
			cellsChanged = true;
		}
		if(cellsChanged) {
			cellsChanged = false;
			grid.postEvent(new appeng.api.networking.events.MENetworkCellArrayUpdate());
		}

		int bucket = (int) (storage.totalItems / 10_000); // 0.1 AE/t steps
		if(bucket != lastPowerBucket) {
			lastPowerBucket = bucket;
			grid.postEvent(new MENetworkPowerIdleChange(n));
		}
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void postRemoval(ItemStack proto, long amount) {
		queueCorrection(proto, -amount);
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public IGridNode getGridNode(ForgeDirection dir) {
		return (IGridNode) node;
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public AECableType getCableConnectionType(ForgeDirection dir) {
		return AECableType.SMART;
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public void securityBreak() {
		worldObj.func_147480_a(xCoord, yCoord, zCoord, true);
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public IGridNode getActionableNode() {
		return (IGridNode) node;
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public List<IMEInventoryHandler> getCellArray(StorageChannel channel) {
		if(channel != StorageChannel.ITEMS) return Collections.emptyList();
		if(inventory == null) inventory = new BridgeMEInventory(this);
		return Collections.singletonList((IMEInventoryHandler) inventory);
	}

	@Override
	public int getPriority() {
		return priority;
	}

	@Override
	@Optional.Method(modid = "appliedenergistics2")
	public void saveChanges(IMEInventory inv) {
		this.markDirty();
	}

	@Override
	public void invalidate() {
		super.invalidate();
		destroyNode();
	}

	@Override
	public void onChunkUnload() {
		super.onChunkUnload();
		destroyNode();
	}

	private void destroyNode() {
		if(node != null && AE2_LOADED) destroyNodeAE2();
		node = null;
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void destroyNodeAE2() {
		((IGridNode) node).destroy();
	}

	@Optional.Interface(iface = "appeng.api.networking.IGridBlock", modid = "appliedenergistics2")
	private class BridgeGridBlock implements IGridBlock {
		/** 2 AE/t plus 1 AE/t per 100k stored items: holding matter costs power */
		@Override public double getIdlePowerUsage() { return 2D + (storage != null ? storage.totalItems / 100_000D : 0D); }
		@Override public EnumSet<GridFlags> getFlags() { return EnumSet.of(GridFlags.REQUIRE_CHANNEL); }
		@Override public boolean isWorldAccessible() { return true; }
		@Override public DimensionalCoord getLocation() { return new DimensionalCoord(TileEntityMEBridge.this); }
		@Override public AEColor getGridColor() { return AEColor.Transparent; }
		@Override public void onGridNotification(GridNotification notification) { }
		@Override public void setNetworkStatus(IGrid grid, int channelsInUse) { }
		@Override public EnumSet<ForgeDirection> getConnectableSides() { return EnumSet.complementOf(EnumSet.of(ForgeDirection.UNKNOWN)); }
		@Override public IGridHost getMachine() { return TileEntityMEBridge.this; }
		@Override public void gridChanged() { }
		@Override public ItemStack getMachineRepresentation() { return new ItemStack(ModBlocks.machine_me_bridge, 1, getTier()); }
	}

	/*
	 * Player actions
	 */

	private long writeOffArmed = -100;

	/**
	 * Sneak + right click with an empty hand: shows the lost types; a second click within 5 seconds writes them off.
	 * The only way to remove items without taking them out, and only for types the archiver could not restore.
	 */
	public void onPlayerWriteOff(net.minecraft.entity.player.EntityPlayer player) {
		int lost = getStorage().getLostTypes();
		if(lost == 0) {
			player.addChatMessage(new net.minecraft.util.ChatComponentTranslation("tile.machine_me_bridge.noLost"));
			return;
		}
		long now = worldObj.getTotalWorldTime();
		if(now - writeOffArmed > 100) {
			writeOffArmed = now;
			player.addChatMessage(new net.minecraft.util.ChatComponentTranslation("tile.machine_me_bridge.confirmWriteOff", lost));
			return;
		}
		writeOffArmed = -100;
		long items = 0;
		for(TypeEntry t : storage.writeOffLost()) {
			items += t.count;
			if(AE2_LOADED) postRemoval(t.proto, t.count);
		}
		player.addChatMessage(new net.minecraft.util.ChatComponentTranslation("tile.machine_me_bridge.writtenOff", lost, items));
		this.markDirty();
	}

	/** Everything the bridge knows, for the dropped block item */
	public NBTTagCompound writeDropData() {
		NBTTagCompound data = new NBTTagCompound();
		data.setInteger("priority", priority);
		NBTTagCompound bridge = new NBTTagCompound();
		getStorage().writeToNBT(bridge);
		data.setTag("bridge", bridge);
		return data;
	}

	public void readDropData(NBTTagCompound data) {
		this.priority = data.getInteger("priority");
		this.storage = null;
		getStorage().readFromNBT(data.getCompoundTag("bridge"));
		this.lastOps = storage.ops;
		this.markDirty();
	}

	/*
	 * Persistence
	 */

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.tier = nbt.hasKey("tier") ? nbt.getInteger("tier") : -1;
		this.priority = nbt.getInteger("priority");
		int t = Math.max(0, tier);
		this.storage = new BridgeStorage(MAX_TYPES[t], CACHE_BYTES[t]);
		this.storage.readFromNBT(nbt.getCompoundTag("bridge"));
		this.lastOps = storage.ops;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setInteger("tier", getTier());
		nbt.setInteger("priority", priority);
		NBTTagCompound data = new NBTTagCompound();
		getStorage().writeToNBT(data);
		nbt.setTag("bridge", data);
	}

	/*
	 * OpenComputers API
	 */

	@Override
	@Optional.Method(modid = "OpenComputers")
	public String getComponentName() {
		return "ntm_me_bridge";
	}

	/** pull() -> {type="commit"|"fetch"|"trigger", id=string, data=string (commit only), count=number (trigger only)} or nil */
	@Callback(direct = true, doc = "function():table -- next request: commit (store data), fetch (supply the pattern) or trigger; nil if none")
	@Optional.Method(modid = "OpenComputers")
	public Object[] pull(Context context, Arguments args) {
		subscribe(context);
		Request r = getStorage().pull();
		if(r == null) return new Object[] {null};
		Map<String, Object> out = new HashMap<>();
		out.put("type", r.kind);
		out.put("id", r.id);
		if(r.kind.equals("commit")) {
			byte[] data = storage.getCommitData(r.id);
			if(data == null) return pull(context, args);
			out.put("data", data);
		}
		if(r.kind.equals("trigger")) out.put("count", Long.parseLong(r.extra));
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(id:string):boolean -- confirms that a committed pattern is stored")
	@Optional.Method(modid = "OpenComputers")
	public Object[] ack(Context context, Arguments args) {
		return new Object[] {getStorage().ack(args.checkString(0))};
	}

	@Callback(direct = true, doc = "function(id:string, data:string):boolean[, reason:string] -- hands a stored pattern back (fetch answer or prefetch). Reasons: wrong_data (type marked lost), cache_full (try again later), not_ready, unknown_type")
	@Optional.Method(modid = "OpenComputers")
	public Object[] supply(Context context, Arguments args) {
		BridgeStorage.SupplyResult result = getStorage().supply(args.checkString(0), args.checkByteArray(1));
		return result == BridgeStorage.SupplyResult.OK ? new Object[] {true} : new Object[] {false, result.key()};
	}

	@Callback(direct = true, doc = "function(id:string):boolean -- the program cannot find this pattern: the type stays listed but unavailable until restored with supply()")
	@Optional.Method(modid = "OpenComputers")
	public Object[] reportLost(Context context, Arguments args) {
		return new Object[] {getStorage().reportLost(args.checkString(0))};
	}

	@Callback(direct = true, doc = "function(id:string):boolean -- true if the pattern of this type is in the hot cache")
	@Optional.Method(modid = "OpenComputers")
	public Object[] isResident(Context context, Arguments args) {
		return new Object[] {getStorage().isResident(args.checkString(0))};
	}

	@Callback(direct = true, doc = "function():table -- index: {id, label, count, committed, resident, size}")
	@Optional.Method(modid = "OpenComputers")
	public Object[] listTypes(Context context, Arguments args) {
		List<Map<String, Object>> list = new ArrayList<>();
		for(TypeEntry t : getStorage().snapshotTypes()) {
			Map<String, Object> e = new HashMap<>();
			e.put("id", t.id);
			e.put("label", t.label);
			e.put("count", t.count);
			e.put("committed", t.committed);
			e.put("resident", t.resident);
			e.put("size", t.size);
			e.put("lost", t.lost);
			list.add(e);
		}
		return new Object[] {list.toArray()};
	}

	@Callback(direct = true, doc = "function():table -- statistics")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getStats(Context context, Arguments args) {
		BridgeStorage s = getStorage();
		Map<String, Object> out = new HashMap<>();
		out.put("tier", getTier() + 1);
		out.put("types", s.getTypeCount());
		out.put("maxTypes", s.maxTypes);
		out.put("items", s.totalItems);
		out.put("cacheUsed", s.getResidentBytes());
		out.put("cacheSize", s.cacheBytes);
		out.put("pendingCommits", s.getPendingCommits());
		out.put("pendingFetches", s.getPendingFetches());
		out.put("queue", s.getQueueSize());
		out.put("hits", s.hits);
		out.put("misses", s.misses);
		out.put("hitRate", s.hits + s.misses == 0 ? 1D : (double) s.hits / (s.hits + s.misses));
		out.put("commits", s.commits);
		out.put("fetches", s.fetches);
		out.put("avgFetchTicks", s.fetches == 0 ? 0D : (double) s.fetchLatencySum / s.fetches);
		out.put("voided", s.voided);
		out.put("lostTypes", s.getLostTypes());
		out.put("bytesPerType", s.getBytesPerType());
		out.put("opsPerSecond", opsPerSecond);
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(id:string[, rule:table]) -- rule {max=number, void=boolean, quota=number per player per hour, players={name=quota}}; no rule clears it")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setRule(Context context, Arguments args) {
		String id = args.checkString(0);
		if(!args.isTable(1)) { getStorage().setRule(id, null); return new Object[] {true}; }
		Map table = args.checkTable(1);
		Rule rule = new Rule();
		if(table.get("max") instanceof Number) rule.max = ((Number) table.get("max")).longValue();
		if(table.get("void") instanceof Boolean) rule.voidExcess = (Boolean) table.get("void");
		if(table.get("quota") instanceof Number) rule.quota = ((Number) table.get("quota")).longValue();
		if(table.get("players") instanceof Map) {
			for(Object e : ((Map) table.get("players")).entrySet()) {
				Map.Entry entry = (Map.Entry) e;
				if(entry.getValue() instanceof Number) rule.playerQuota.put(String.valueOf(entry.getKey()), ((Number) entry.getValue()).longValue());
			}
		}
		getStorage().setRule(id, rule);
		return new Object[] {true};
	}

	@Callback(direct = true, doc = "function():table -- all rules")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getRules(Context context, Arguments args) {
		Map<String, Object> out = new HashMap<>();
		for(Map.Entry<String, Rule> e : getStorage().getRules().entrySet()) {
			Map<String, Object> r = new HashMap<>();
			r.put("max", e.getValue().max);
			r.put("void", e.getValue().voidExcess);
			r.put("quota", e.getValue().quota);
			r.put("players", new HashMap<>(e.getValue().playerQuota));
			out.put(e.getKey(), r);
		}
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(id:string[, below:number]) -- queue a trigger request when the count drops below the value; no value clears it")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setTrigger(Context context, Arguments args) {
		subscribe(context);
		getStorage().setTrigger(args.checkString(0), args.optInteger(1, -1));
		return new Object[] {true};
	}

	@Callback(direct = true, doc = "function([n:number]):table -- last n log entries {time, actor, id, delta}")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getLog(Context context, Arguments args) {
		List<Map<String, Object>> list = new ArrayList<>();
		for(LogEntry e : getStorage().getLog(Math.max(1, Math.min(BridgeStorage.LOG_SIZE, args.optInteger(0, 32))))) {
			Map<String, Object> m = new HashMap<>();
			m.put("time", e.time);
			m.put("actor", e.actor);
			m.put("id", e.id);
			m.put("delta", e.delta);
			list.add(m);
		}
		return new Object[] {list.toArray()};
	}

	@Callback(direct = true, doc = "function([priority:number]):number -- gets or sets the storage priority")
	@Optional.Method(modid = "OpenComputers")
	public Object[] priority(Context context, Arguments args) {
		if(args.count() > 0) {
			this.priority = args.checkInteger(0);
			this.cellsChanged = true;
			this.dirtyFromOC = true;
		}
		return new Object[] {priority};
	}
}
