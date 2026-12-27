package com.hbm.tileentity.machine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.hbm.blocks.ModBlocks;
import com.hbm.handler.CompatHandler;
import com.hbm.handler.mebridge.BridgeMEInventory;
import com.hbm.handler.mebridge.BridgeSavedData;
import com.hbm.handler.mebridge.BridgeStorage;
import com.hbm.handler.mebridge.BridgeStorage.Request;
import com.hbm.handler.mebridge.BridgeStorage.Rule;
import com.hbm.handler.mebridge.BridgeStorage.TypeEntry;
import com.hbm.handler.mebridge.MatterBlocks;
import com.hbm.main.MainRegistry;

import appeng.api.AEApi;
import appeng.api.config.SecurityPermissions;
import appeng.api.networking.GridFlags;
import appeng.api.networking.GridNotification;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridBlock;
import appeng.api.networking.IGridHost;
import appeng.api.networking.IGridNode;
import appeng.api.networking.events.MENetworkPowerIdleChange;
import appeng.api.networking.security.ISecurityGrid;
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
import cpw.mods.fml.common.FMLCommonHandler;
import cpw.mods.fml.common.Optional;
import cpw.mods.fml.relauncher.Side;
import li.cil.oc.api.machine.Arguments;
import li.cil.oc.api.machine.Callback;
import li.cil.oc.api.machine.Context;
import li.cil.oc.api.machine.LimitReachedException;
import li.cil.oc.api.network.SimpleComponent;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.ChatComponentTranslation;
import net.minecraft.world.World;
import net.minecraftforge.common.DimensionManager;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * ME Data Bridge: only a connector between an AE2 network and an OpenComputers computer. The items are data blocks the
 * computer's archiver program keeps on its drives, see {@link BridgeStorage}. The bridge's own data (types, counts,
 * rules) lives in {@link BridgeSavedData} under the bridge's id, the tile only keeps the id.
 */
@Optional.InterfaceList({
	@Optional.Interface(iface = "appeng.api.storage.ICellContainer", modid = "appliedenergistics2"),
	@Optional.Interface(iface = "li.cil.oc.api.network.SimpleComponent", modid = "OpenComputers")
})
public class TileEntityMEBridge extends TileEntity implements ICellContainer, SimpleComponent, CompatHandler.OCComponent {

	private static final boolean AE2_LOADED = cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2");
	private static final boolean OC_LOADED = cpw.mods.fml.common.Loader.isModLoaded("OpenComputers");
	/** An archiver that waits for work still pulls every 5 seconds */
	public static final long ARCHIVER_TIMEOUT = 200;

	/** Id of the bridge's data (BridgeSavedData), null until the first server access gives it one */
	public String dataId;
	/** Id this bridge had before it turned out to be a copy (another bridge uses that data), null if none */
	private String copiedId;
	/** Only set on the server thread, the OC thread reads it */
	private volatile BridgeSavedData data;
	/** Client and pre-load stand-in, never saved */
	private BridgeStorage dummy;
	/** Data of a bridge saved before the data moved out of the tile, moved over on first access */
	private NBTTagCompound legacy;
	/** AE2 player id of whoever placed the bridge (secured networks check it), -1 if unknown */
	public int ownerId = -1;
	private NBTTagCompound nodeTag;

	private Object node; // IGridNode, kept as Object so the class loads without AE2
	private Object gridBlock;
	private Object inventory;
	private final List<Object[]> corrections = new ArrayList<>(); // {ItemStack, Long delta, IGrid}
	private int lastPowerBucket = -1;
	/** AE2 has to read the cell array again, posted on the next tick */
	private boolean cellsChanged;
	private boolean wasActive;
	private boolean clocksStarted;
	/** Programs may change the rules and the priority. Kept by the tile: a moved bridge is locked again. */
	public volatile boolean policyUnlocked;

	/** Server tick of the last pull() */
	private volatile long lastPull = -1_000_000;
	private long lastOps;
	private volatile double opsPerSecond;

	public BridgeStorage getStorage() {
		BridgeSavedData d = getData();
		if(d != null) return d.storage;
		if(dummy == null) dummy = new BridgeStorage("");
		return dummy;
	}

	public int getBridgePriority() {
		BridgeSavedData d = getData();
		return d != null ? d.priority : 0;
	}

	/** Server thread only: the bridge's data, bound to this position. A second bridge with the same id (a copied item) gets data of its own. */
	public synchronized BridgeSavedData getData() {
		if(data != null) return data;
		if(worldObj == null || worldObj.isRemote || MinecraftServer.getServer() == null) return null;
		String here = BridgeSavedData.pos(worldObj, xCoord, yCoord, zCoord);
		BridgeSavedData bound = null;
		if(dataId != null) {
			BridgeSavedData d = BridgeSavedData.get(dataId);
			if(d.boundTo.isEmpty() || d.boundTo.equals(here) || !isUsedAt(d.boundTo, dataId)) {
				bound = d;
			} else {
				copiedId = dataId;
				MainRegistry.logger.warn("The ME Data Bridge at " + here + " is a copy: its data " + dataId + " belongs to the bridge at " + d.boundTo + ". It starts empty.");
			}
		}
		if(bound == null) {
			dataId = BridgeSavedData.newId();
			bound = BridgeSavedData.get(dataId);
		}
		bound.boundTo = here;
		if(legacy != null) {
			bound.storage.readFromNBT(legacy.getCompoundTag("bridge"));
			bound.priority = legacy.getInteger("priority");
			legacy = null;
		}
		clocksStarted = false;
		bound.markDirty();
		data = bound; // last, the OC thread may use it from here on
		super.markDirty();
		return bound;
	}

	/** Whether the bridge with this data still stands at the position the data is bound to (if not, this one was moved) */
	private static boolean isUsedAt(String pos, String id) {
		String[] p = pos.split(":");
		World world = DimensionManager.getWorld(Integer.parseInt(p[0]));
		if(world == null) return true; // cannot tell
		TileEntity te = world.getTileEntity(Integer.parseInt(p[1]), Integer.parseInt(p[2]), Integer.parseInt(p[3]));
		return te instanceof TileEntityMEBridge && id.equals(((TileEntityMEBridge) te).dataId);
	}

	/** Takes over the data an item carried (placement) */
	public void adoptData(String id) {
		if(!BridgeSavedData.isValidId(id)) return;
		this.dataId = id;
		this.data = null;
		this.copiedId = null;
		getData();
		this.cellsChanged = true;
	}

	/** Id the dropped item carries, null if there is nothing worth keeping (it drops as a plain block) */
	public String dropId() {
		BridgeSavedData d = getData();
		if(d == null || d.isPristine()) return null;
		return dataId;
	}

	/** The block is gone: the data is free for the item, or cleared if there is nothing worth keeping */
	public void releaseData() {
		BridgeSavedData d = getData();
		if(d == null) return;
		d.boundTo = "";
		if(d.isPristine()) d.discard();
		d.markDirty();
	}

	@Override
	public void markDirty() {
		super.markDirty();
		if(data != null) data.markDirty();
	}

	/*
	 * Server tick
	 */

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;
		MatterBlocks.loadKey(); // block data is made from the world key, the OC thread needs it loaded
		BridgeStorage storage = getStorage();
		long time = worldObj.getTotalWorldTime();
		if(!clocksStarted) {
			storage.restartClocks(time);
			clocksStarted = true;
		}
		storage.archiverOnline = time - lastPull < ARCHIVER_TIMEOUT && getData().isReadable();
		storage.tick(time);
		if(storage.takeSignal() && OC_LOADED) signalOC();
		if(time % 20 == 0) {
			opsPerSecond = storage.ops - lastOps;
			lastOps = storage.ops;
		}
		if(AE2_LOADED) updateAE2();
	}

	/** The network counted items that are gone now, post a correction next tick */
	public synchronized void queueCorrection(ItemStack stack, long delta) {
		Object grid = AE2_LOADED ? countingGrid() : null;
		if(grid != null) corrections.add(new Object[] {stack.copy(), delta, grid});
	}

	/** The grid that counts this bridge's items, null while the bridge is not part of a network's storage */
	@Optional.Method(modid = "appliedenergistics2")
	private Object countingGrid() {
		return wasActive && node != null && ((IGridNode) node).isActive() ? ((IGridNode) node).getGrid() : null;
	}

	/*
	 * OC signals: computers that call pull() get "me_request" when there is work again after a pull() found none
	 */

	/** Context -> tick of its last pull() */
	private final Map<Object, Long> subscribers = Collections.synchronizedMap(new LinkedHashMap<>());

	@Optional.Method(modid = "OpenComputers")
	private void subscribe(Context context) {
		subscribers.put(context, worldObj.getTotalWorldTime());
	}

	@Optional.Method(modid = "OpenComputers")
	private void signalOC() {
		synchronized(subscribers) {
			long time = worldObj.getTotalWorldTime();
			Iterator<Map.Entry<Object, Long>> it = subscribers.entrySet().iterator();
			while(it.hasNext()) {
				Map.Entry<Object, Long> e = it.next();
				Context ctx = (Context) e.getKey();
				if(!ctx.isRunning() || time - e.getValue() >= ARCHIVER_TIMEOUT) { it.remove(); continue; }
				ctx.signal("me_request");
			}
		}
	}

	/*
	 * AE2
	 */

	@Optional.Method(modid = "appliedenergistics2")
	private void updateAE2() {
		if(node == null) {
			gridBlock = new BridgeGridBlock();
			IGridNode created = AEApi.instance().createGridNode((IGridBlock) gridBlock);
			// owner first, like AE2's own devices: a secured network checks the node's player before it connects
			if(nodeTag != null) created.loadFromNBT("node", nodeTag);
			if(ownerId >= 0) created.setPlayerID(ownerId);
			node = created;
			created.updateState();
		}
		IGridNode n = (IGridNode) node;
		IGrid grid = n.getGrid();
		if(grid == null) return;
		checkPolicy(grid);

		List<Object[]> todo;
		synchronized(this) {
			todo = new ArrayList<>(corrections);
			corrections.clear();
		}
		if(!todo.isEmpty()) {
			List<IAEItemStack> changes = new ArrayList<>();
			Object counting = countingGrid();
			for(Object[] c : todo) {
				if(c[2] != counting) continue; // AE2 rereads the storage when it joins or leaves a network
				IAEItemStack s = AEApi.instance().storage().createItemStack((ItemStack) c[0]);
				if(s == null) continue;
				s.setStackSize((Long) c[1]);
				changes.add(s);
			}
			IStorageGrid sg = grid.getCache(IStorageGrid.class);
			if(sg != null && !changes.isEmpty()) sg.postAlterationOfStoredItems(StorageChannel.ITEMS, changes, new MachineSource(this));
		}

		// AE2 decides whether a storage provider counts when the cell array is updated: tell it whenever the node
		// becomes active or inactive (booting network, channel assigned or lost), like the ME drive does
		boolean active = n.isActive();
		if(active != wasActive) {
			wasActive = active;
			cellsChanged = true;
		}
		if(cellsChanged) updateCells();

		int bucket = (int) (getStorage().totalItems / 10_000); // 0.1 AE/t steps
		if(bucket != lastPowerBucket) {
			lastPowerBucket = bucket;
			grid.postEvent(new MENetworkPowerIdleChange(n));
		}
	}

	/**
	 * The bridge may have been unlocked before it joined this network: a secured one only keeps rules and priority
	 * approved on a network of the same owner, or by somebody with build rights here.
	 */
	@Optional.Method(modid = "appliedenergistics2")
	private void checkPolicy(IGrid grid) {
		BridgeSavedData d = getData();
		if(d == null || !policyUnlocked && d.priority == 0 && !d.storage.hasRules()) return;
		ISecurityGrid security = grid.getCache(ISecurityGrid.class);
		if(security == null || !security.isAvailable() || d.policyNetwork != -1 && d.policyNetwork == security.getOwner()) return;
		if(security.hasPermission(d.policyBy, SecurityPermissions.BUILD)) return;
		synchronized(d.storage) { // setRule runs on the OC thread
			policyUnlocked = false;
			d.storage.clearRules();
		}
		d.priority = 0;
		cellsChanged = true;
		this.markDirty();
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void updateCells() {
		IGrid grid = node != null ? ((IGridNode) node).getGrid() : null;
		cellsChanged = grid == null;
		if(grid != null) grid.postEvent(new appeng.api.networking.events.MENetworkCellArrayUpdate());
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
		return getBridgePriority();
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
		subscribers.clear();
		if(node != null && AE2_LOADED) destroyNodeAE2();
		node = null;
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void destroyNodeAE2() {
		((IGridNode) node).destroy();
	}

	@Optional.Interface(iface = "appeng.api.networking.IGridBlock", modid = "appliedenergistics2")
	private class BridgeGridBlock implements IGridBlock {
		/** 2 AE/t plus 1 AE/t per 100k stored items */
		@Override public double getIdlePowerUsage() { return 2D + getStorage().totalItems / 100_000D; }
		@Override public EnumSet<GridFlags> getFlags() { return EnumSet.of(GridFlags.REQUIRE_CHANNEL); }
		@Override public boolean isWorldAccessible() { return true; }
		@Override public DimensionalCoord getLocation() { return new DimensionalCoord(TileEntityMEBridge.this); }
		@Override public AEColor getGridColor() { return AEColor.Transparent; }
		@Override public void onGridNotification(GridNotification notification) { }
		@Override public void setNetworkStatus(IGrid grid, int channelsInUse) { }
		@Override public EnumSet<ForgeDirection> getConnectableSides() { return EnumSet.complementOf(EnumSet.of(ForgeDirection.UNKNOWN)); }
		@Override public IGridHost getMachine() { return TileEntityMEBridge.this; }
		@Override public void gridChanged() { }
		@Override public ItemStack getMachineRepresentation() { return new ItemStack(ModBlocks.machine_me_bridge); }
	}

	/*
	 * Player actions
	 */

	/** Player name -> {tick armed, lost revision shown} */
	private final Map<String, long[]> writeOffArmed = new HashMap<>();

	/** Right click with an empty hand: what the bridge is doing */
	public void onPlayerInspect(EntityPlayer player) {
		BridgeStorage s = getStorage();
		if(!getData().isReadable()) {
			chat(player, "tile.machine_me_bridge.status.unreadable", dataId);
			return;
		}
		if(copiedId != null) chat(player, "tile.machine_me_bridge.status.copy", copiedId);
		boolean archiver = worldObj.getTotalWorldTime() - lastPull < ARCHIVER_TIMEOUT;
		chat(player, "tile.machine_me_bridge.status.items", s.getTypeCount(), s.totalItems);
		chat(player, "tile.machine_me_bridge.status.blocks", s.getStoredBlocks(), s.getStoredBlocks() * BridgeStorage.BLOCK_BYTES / 1024, s.getPendingBlocks(), BridgeStorage.MAX_PENDING);
		chat(player, archiver ? "tile.machine_me_bridge.status.archiver" : "tile.machine_me_bridge.status.noArchiver");
		if(s.getFrozenTypes() > 0) chat(player, "tile.machine_me_bridge.status.frozen", s.getFrozenTypes());
		chat(player, policyUnlocked ? "tile.machine_me_bridge.policy.unlocked" : "tile.machine_me_bridge.policy.locked");
	}

	/** Screwdriver: whether programs may change the rules and the priority. Needs build rights on a secured network. */
	public void onPlayerTogglePolicy(EntityPlayer player) {
		if(AE2_LOADED && !mayBuild(player)) {
			chat(player, "tile.machine_me_bridge.noPermission");
			return;
		}
		if(AE2_LOADED && !policyUnlocked) approvePolicy(player);
		policyUnlocked = !policyUnlocked;
		chat(player, policyUnlocked ? "tile.machine_me_bridge.policy.unlocked" : "tile.machine_me_bridge.policy.locked");
		this.markDirty();
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void approvePolicy(EntityPlayer player) {
		BridgeSavedData d = getData();
		if(d == null) return;
		IGrid grid = node != null ? ((IGridNode) node).getGrid() : null;
		ISecurityGrid security = grid != null ? grid.getCache(ISecurityGrid.class) : null;
		d.policyBy = AEApi.instance().registries().players().getID(player);
		d.policyNetwork = security != null ? security.getOwner() : -1;
	}

	private static void chat(EntityPlayer player, String key, Object... args) {
		player.addChatMessage(new ChatComponentTranslation(key, args));
	}

	/**
	 * Sneak + right click with an empty hand: shows the types with lost data; a second click by the same player within
	 * 5 seconds writes the lost items off, if the list did not change meanwhile. Needs build rights on a secured network.
	 */
	public void onPlayerWriteOff(EntityPlayer player) {
		if(AE2_LOADED && !mayBuild(player)) {
			chat(player, "tile.machine_me_bridge.noPermission");
			return;
		}
		BridgeStorage s = getStorage();
		int lost = s.getLostTypes();
		if(lost == 0) {
			chat(player, "tile.machine_me_bridge.noLost");
			return;
		}
		long now = worldObj.getTotalWorldTime();
		String name = player.getCommandSenderName();
		long[] armed = writeOffArmed.get(name);
		if(armed == null || now - armed[0] > 100 || armed[1] != s.getLostRevision()) {
			writeOffArmed.put(name, new long[] {now, s.getLostRevision()});
			chat(player, "tile.machine_me_bridge.confirmWriteOff", lost);
			return;
		}
		writeOffArmed.remove(name);
		List<TypeEntry> removed = s.writeOffLost((int) armed[1]);
		if(removed == null) {
			chat(player, "tile.machine_me_bridge.lostChanged");
			return;
		}
		long items = 0;
		for(TypeEntry t : removed) {
			items += t.count;
			if(AE2_LOADED) queueCorrection(t.proto, -t.count);
		}
		chat(player, "tile.machine_me_bridge.writtenOff", removed.size(), items);
		this.markDirty();
	}

	@Optional.Method(modid = "appliedenergistics2")
	private boolean mayBuild(EntityPlayer player) {
		if(node == null || ((IGridNode) node).getGrid() == null) return true;
		ISecurityGrid security = ((IGridNode) node).getGrid().getCache(ISecurityGrid.class);
		return security == null || security.hasPermission(player, SecurityPermissions.BUILD);
	}

	/** The placer becomes the node's owner, like with AE2's own devices */
	public void setOwner(EntityPlayer player) {
		if(AE2_LOADED) setOwnerAE2(player);
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void setOwnerAE2(EntityPlayer player) {
		this.ownerId = AEApi.instance().registries().players().getID(player);
		if(node != null) ((IGridNode) node).setPlayerID(ownerId);
		this.markDirty();
	}

	/*
	 * Persistence: the tile only keeps the data id
	 */

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.dataId = BridgeSavedData.isValidId(nbt.getString("dataId")) ? nbt.getString("dataId") : null;
		this.copiedId = nbt.hasKey("copiedId") ? nbt.getString("copiedId") : null;
		this.ownerId = nbt.hasKey("owner") ? nbt.getInteger("owner") : -1;
		this.policyUnlocked = nbt.getBoolean("policyUnlocked");
		this.nodeTag = nbt.hasKey("node") ? nbt.getCompoundTag("node") : null;
		this.data = null;
		// bridges from before the data moved out of the tile
		if(this.dataId == null && nbt.hasKey("bridge")) {
			this.legacy = new NBTTagCompound();
			legacy.setTag("bridge", nbt.getCompoundTag("bridge"));
			legacy.setInteger("priority", nbt.getInteger("priority"));
		}
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		if(dataId != null) nbt.setString("dataId", dataId);
		if(copiedId != null) nbt.setString("copiedId", copiedId);
		nbt.setInteger("owner", ownerId);
		nbt.setBoolean("policyUnlocked", policyUnlocked);
		if(AE2_LOADED && node != null) writeNodeAE2(nbt);
		else if(nodeTag != null) nbt.setTag("node", nodeTag);
	}

	@Optional.Method(modid = "appliedenergistics2")
	private void writeNodeAE2(NBTTagCompound nbt) {
		NBTTagCompound tag = new NBTTagCompound();
		((IGridNode) node).saveToNBT("node", tag);
		nbt.setTag("node", tag);
	}

	/*
	 * OpenComputers API. Direct callbacks run on an OC thread, only the server thread may load the data.
	 */

	/** Until the data is there OC repeats the call on the server thread, that is what it does with a LimitReachedException */
	@Optional.Method(modid = "OpenComputers")
	private BridgeSavedData getDataOC() throws LimitReachedException {
		BridgeSavedData d = data;
		if(d != null && MatterBlocks.isKeyLoaded()) return d;
		if(FMLCommonHandler.instance().getEffectiveSide() != Side.SERVER) throw new LimitReachedException();
		MatterBlocks.loadKey();
		return getData();
	}

	@Override
	@Optional.Method(modid = "OpenComputers")
	public String getComponentName() {
		return "ntm_me_bridge";
	}

	@Callback(direct = true, doc = "function():table -- next request {type=\"store\", id=string, data=string} (keep it, then ack(id)), {type=\"free\", id=string} (delete it, then freed(id)) or {type=\"verify\", id=string} (supply(id, data)); nil if none")
	@Optional.Method(modid = "OpenComputers")
	public Object[] pull(Context context, Arguments args) throws LimitReachedException {
		BridgeStorage storage = getDataOC().storage;
		subscribe(context);
		lastPull = worldObj.getTotalWorldTime();
		Request r = storage.pull();
		if(r == null) return new Object[] {null};
		Map<String, Object> out = new HashMap<>();
		out.put("type", r.kind);
		out.put("id", r.blockId());
		if(r.kind.equals("store")) out.put("data", storage.blockData(r));
		return new Object[] {out};
	}

	@Callback(direct = true, doc = "function(id:string):boolean -- the block of a store request from pull() is kept on a drive; false: it is not needed any more, delete it")
	@Optional.Method(modid = "OpenComputers")
	public Object[] ack(Context context, Arguments args) throws LimitReachedException {
		return new Object[] {getDataOC().storage.ack(args.checkString(0))};
	}

	@Callback(direct = true, doc = "function(id:string):boolean -- the block of a free request is deleted")
	@Optional.Method(modid = "OpenComputers")
	public Object[] freed(Context context, Arguments args) throws LimitReachedException {
		return new Object[] {getDataOC().storage.freed(args.checkString(0))};
	}

	@Callback(direct = true, doc = "function(id:string, data:string):boolean -- hands a stored block back (answer to verify); a wrong block freezes its type")
	@Optional.Method(modid = "OpenComputers")
	public Object[] supply(Context context, Arguments args) throws LimitReachedException {
		return new Object[] {getDataOC().storage.supply(args.checkString(0), args.checkByteArray(1))};
	}

	@Callback(direct = true, doc = "function():string -- the bridge's id: stays the same when the bridge is moved, a good folder name")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getId(Context context, Arguments args) throws LimitReachedException {
		return new Object[] {getDataOC().storage.bridgeId};
	}

	@Callback(direct = true, limit = 4, doc = "function([offset:number[, limit:number]]):table, number -- a page of the index (default the first 256 types) {id, label, count, blocks, pending, frozen} and the number of types")
	@Optional.Method(modid = "OpenComputers")
	public Object[] listTypes(Context context, Arguments args) throws LimitReachedException {
		List<Map<String, Object>> list = new ArrayList<>();
		BridgeStorage storage = getDataOC().storage;
		int offset = Math.max(0, args.optInteger(0, 0));
		int limit = Math.max(1, Math.min(1024, args.optInteger(1, 256)));
		for(TypeEntry t : storage.snapshotTypes(offset, limit)) {
			Map<String, Object> e = new HashMap<>();
			e.put("id", t.id);
			e.put("label", t.label);
			e.put("count", t.count);
			e.put("blocks", t.blocks());
			e.put("pending", t.pending.size());
			e.put("frozen", t.isFrozen());
			list.add(e);
		}
		return new Object[] {list.toArray(), storage.getTypeCount()};
	}

	/** Counted once per tick: it walks all types */
	private volatile Map<String, Object> stats;
	private volatile long statsTick;

	@Callback(direct = true, limit = 4, doc = "function():table -- statistics")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getStats(Context context, Arguments args) throws LimitReachedException {
		long time = worldObj.getTotalWorldTime();
		if(stats != null && statsTick == time) return new Object[] {stats};
		BridgeStorage s = getDataOC().storage;
		Map<String, Object> out = new HashMap<>();
		synchronized(s) { // all numbers from the same moment
			out.put("types", s.getTypeCount());
			out.put("items", s.totalItems);
			out.put("blocks", s.getStoredBlocks());
			out.put("pendingBlocks", s.getPendingBlocks());
			out.put("queue", s.getQueueSize());
			out.put("frozenTypes", s.getFrozenTypes());
			out.put("bytes", s.getStoredBlocks() * BridgeStorage.BLOCK_BYTES); // what a naive archiver keeps: compare with your drives
			out.put("verified", s.verified);
			out.put("avgVerifyTicks", s.verified == 0 ? 0D : (double) s.verifyTicks / s.verified);
			out.put("failedChecks", s.failedChecks);
			out.put("voided", s.voided);
		}
		out.put("maxPending", BridgeStorage.MAX_PENDING);
		out.put("blockBytes", BridgeStorage.BLOCK_BYTES);
		out.put("itemsPerBlock", BridgeStorage.itemsPerBlock());
		out.put("verifyDeadline", BridgeStorage.VERIFY_TICKS);
		out.put("opsPerSecond", opsPerSecond);
		out.put("policyUnlocked", policyUnlocked);
		stats = out;
		statsTick = time;
		return new Object[] {out};
	}

	private static final String POLICY_LOCKED = "locked: a player has to use a screwdriver on the bridge first";

	@Callback(direct = true, doc = "function(id:string[, rule:table]) -- rule {max=number, void=boolean}: keep at most max items of the type, void the rest if void is true; no rule clears it. Needs a bridge unlocked with a screwdriver")
	@Optional.Method(modid = "OpenComputers")
	public Object[] setRule(Context context, Arguments args) throws LimitReachedException {
		String id = args.checkString(0);
		if(!policyUnlocked) return new Object[] {null, POLICY_LOCKED};
		BridgeStorage storage = getDataOC().storage;
		if(!args.isTable(1)) return applyRule(storage, id, null);
		Map table = args.checkTable(1);
		Rule rule = new Rule();
		if(table.get("max") instanceof Number) rule.max = ((Number) table.get("max")).longValue();
		if(table.get("max") instanceof Double && ((Double) table.get("max")).isNaN()) return new Object[] {null, "max is not a number"};
		if(table.get("void") instanceof Boolean) rule.voidExcess = (Boolean) table.get("void");
		return applyRule(storage, id, rule);
	}

	private Object[] applyRule(BridgeStorage storage, String id, Rule rule) {
		synchronized(storage) { // the network may lock the bridge meanwhile
			if(!policyUnlocked) return new Object[] {null, POLICY_LOCKED};
			if(!storage.setRule(id, rule)) return new Object[] {null, "id too long or too many rules (at most " + BridgeStorage.MAX_RULES + ")"};
			return new Object[] {true};
		}
	}

	@Callback(direct = true, limit = 4, doc = "function():table -- all rules")
	@Optional.Method(modid = "OpenComputers")
	public Object[] getRules(Context context, Arguments args) throws LimitReachedException {
		Map<String, Object> out = new HashMap<>();
		for(Map.Entry<String, Rule> e : getDataOC().storage.getRules().entrySet()) {
			Map<String, Object> r = new HashMap<>();
			r.put("max", e.getValue().max);
			r.put("void", e.getValue().voidExcess);
			out.put(e.getKey(), r);
		}
		return new Object[] {out};
	}

	/** Not direct: AE2 keeps its storages sorted by priority, so a change and its cell update belong on the server thread */
	@Callback(doc = "function([priority:number]):number -- gets or sets the storage priority. Setting needs a bridge unlocked with a screwdriver")
	@Optional.Method(modid = "OpenComputers")
	public Object[] priority(Context context, Arguments args) {
		BridgeSavedData d = getData();
		if(d == null) return new Object[] {0};
		if(args.count() > 0) {
			if(!policyUnlocked) return new Object[] {null, POLICY_LOCKED};
			d.priority = args.checkInteger(0);
			d.markDirty();
			if(AE2_LOADED) updateCells();
		}
		return new Object[] {d.priority};
	}
}
