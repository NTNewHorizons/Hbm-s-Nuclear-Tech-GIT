package com.hbm.handler.mebridge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

import com.hbm.util.InventoryUtil;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/**
 * The state of an ME Data Bridge, independent of AE2 and OpenComputers. The bridge is only a connector: the capacity is
 * the drive space of the archiver program.
 * <ul>
 * <li>The items of a type are kept as data blocks of {@link #BLOCK_BYTES}, one per {@link #ITEMS_PER_BLOCK} items (at
 * least one per type). The bridge hands new blocks to the program ("store"), the program confirms them with ack().
 * Blocks no longer needed are released ("free").</li>
 * <li>Now and then the bridge asks for a random stored block back ("verify"). A wrong or missing answer freezes the type:
 * its items stay listed and counted but cannot be taken out until the right block comes back.</li>
 * <li>At most {@link #MAX_PENDING} blocks wait for their ack. A type whose blocks are not confirmed within
 * {@link #STALE_TICKS} is frozen until they are: the bridge's buffer is no storage. New items are only taken while an
 * archiver runs, and items only come out while one runs.</li>
 * <li>A bug in the program never deletes items. Only a player at the bridge can write off types whose data is lost.</li>
 * </ul>
 * Threads: OC direct callbacks run on the OC executor thread, AE2 and the tile on the server thread. Every public
 * method is synchronized and nothing here touches the world. OC signals are collected under the lock and sent by the
 * tile after it ({@link #drainSignals}).
 */
public class BridgeStorage {

	/** Bytes of one data block, see MatterBlocks.block for its layout */
	public static final int BLOCK_BYTES = MatterBlocks.BLOCK_BYTES;
	/** Items one data block holds: the balance knob of the bridge (an AE2 cell holds 8 items per byte) */
	public static final long ITEMS_PER_BLOCK = 1024;
	/** Blocks that may wait for their ack */
	public static final int MAX_PENDING = 16;
	/** Requests handed out but not answered within this time (10 s) are handed out again */
	public static final long LEASE_TICKS = 200;
	/** Unconfirmed blocks older than this (30 s) freeze their type until they are confirmed */
	public static final long STALE_TICKS = 600;
	/** One check of a random stored block every 10 s */
	public static final long VERIFY_INTERVAL = 200;
	/**
	 * A check must be answered within 3 s, or the type freezes until the right block comes back. A file per block on
	 * one drive answers in time; a big archive spread over servers needs an index in memory and a fast network path.
	 */
	public static final long VERIFY_TICKS = 60;

	public static class TypeEntry {
		public final String id;
		/** Never changed after the type is created, so it can be shared with snapshots */
		public final ItemStack proto;
		public String label = "";
		public long count;
		/** Block number -> tick it was handed out, for blocks without their ack */
		public final TreeMap<Integer, Long> pending = new TreeMap<>();
		/** A check failed: frozen until the right block comes back */
		public boolean verifyFailed;
		/** Unconfirmed blocks are older than STALE_TICKS (worked out every tick) */
		public boolean stale;

		public TypeEntry(String id, ItemStack proto) {
			this.id = id;
			this.proto = proto;
		}

		public int blocks() {
			return blocksFor(count);
		}

		public int storedBlocks() {
			return blocks() - pending.size();
		}

		public boolean isFrozen() {
			return verifyFailed || stale;
		}

		TypeEntry snapshot() {
			TypeEntry t = new TypeEntry(id, proto);
			t.label = label;
			t.count = count;
			t.pending.putAll(pending);
			t.verifyFailed = verifyFailed;
			t.stale = stale;
			return t;
		}
	}

	public static int blocksFor(long count) {
		return count <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, (count + ITEMS_PER_BLOCK - 1) / ITEMS_PER_BLOCK);
	}

	/** A request for the program: kind "store", "free" or "verify" of one block */
	public static class Request {
		public final String kind;
		public final String typeId;
		public final int block;

		public Request(String kind, String typeId, int block) {
			this.kind = kind;
			this.typeId = typeId;
			this.block = block;
		}

		/** What the program sees: "<type id>/<block number>" */
		public String blockId() {
			return BridgeStorage.blockId(typeId, block);
		}

		String key() {
			return kind + "|" + blockId();
		}
	}

	public static String blockId(String typeId, int block) {
		return typeId + "/" + block;
	}

	public static class Rule {
		public long max = -1;
		public boolean voidExcess;
	}

	public final String bridgeId;
	private final LinkedHashMap<String, TypeEntry> types = new LinkedHashMap<>();
	private final ArrayDeque<Request> queue = new ArrayDeque<>();
	/** Request key -> tick it was handed out */
	private final Map<String, Long> inflight = new HashMap<>();
	private final Map<String, Rule> rules = new HashMap<>();
	private final List<Request> signals = new ArrayList<>();
	private final Random rand = new Random();
	private int pendingTotal;
	private long lastVerify;

	/** An archiver asked for work recently (set by the tile) */
	public volatile boolean archiverOnline;
	/** Server time as of the last tick, readable from the OC thread */
	private volatile long now;
	/** Something persistent changed, the tile should mark its data dirty */
	public volatile boolean dirty;

	// statistics
	public long totalItems;
	public long voided;
	public long ops;
	public long verified;
	public long failedChecks;
	/** Sum of the ticks the passed checks took, for the average answer time */
	public long verifyTicks;
	/** Changes whenever the set of types with failed checks changes, so a write-off confirms exactly what was shown */
	private int lostRevision;

	public BridgeStorage(String bridgeId) {
		this.bridgeId = bridgeId;
	}

	/*
	 * Server thread
	 */

	/** Server tick: leases, stale blocks and the periodic check */
	public synchronized void tick(long time) {
		this.now = time;

		Iterator<Map.Entry<String, Long>> it = inflight.entrySet().iterator();
		List<Request> again = new ArrayList<>();
		while(it.hasNext()) {
			Map.Entry<String, Long> e = it.next();
			String[] parts = e.getKey().split("\\|", 2);
			if(now - e.getValue() < (parts[0].equals("verify") ? VERIFY_TICKS : LEASE_TICKS)) continue;
			it.remove();
			int slash = parts[1].lastIndexOf('/');
			String typeId = parts[1].substring(0, slash);
			int block = Integer.parseInt(parts[1].substring(slash + 1));
			TypeEntry t = types.get(typeId);
			if(t == null) continue;
			if(parts[0].equals("store") && t.pending.containsKey(block)) again.add(new Request("store", typeId, block));
			if(parts[0].equals("verify") && block < t.blocks() && !t.pending.containsKey(block)) {
				// no answer: only counts while an archiver runs (a stopped one cannot answer anyway)
				if(archiverOnline && !t.verifyFailed) { t.verifyFailed = true; failedChecks++; lostRevision++; dirty = true; }
				again.add(new Request("verify", typeId, block));
			}
		}
		for(Request r : again) enqueue(r);

		if(pendingTotal > 0) {
			for(TypeEntry t : types.values()) t.stale = !t.pending.isEmpty() && now - t.pending.firstEntry().getValue() > STALE_TICKS;
		}

		if(archiverOnline && now - lastVerify >= VERIFY_INTERVAL) {
			lastVerify = now;
			requestRandomCheck();
		}
	}

	/** Asks for a random stored block back, every stored block equally likely */
	private void requestRandomCheck() {
		long stored = 0;
		for(TypeEntry t : types.values()) stored += t.storedBlocks();
		if(stored <= 0) return;
		long pick = (long) (rand.nextDouble() * stored);
		for(TypeEntry t : types.values()) {
			int s = t.storedBlocks();
			if(pick >= s) { pick -= s; continue; }
			// the pick-th block of this type that is not pending
			int n = 0;
			for(int b = 0; b < t.blocks(); b++) {
				if(t.pending.containsKey(b)) continue;
				if(n++ == pick) { enqueue(new Request("verify", t.id, b)); return; }
			}
			return;
		}
	}

	private static boolean sameType(ItemStack a, ItemStack b) {
		return InventoryUtil.doesStackDataMatch(a, b);
	}

	/** One queued or handed out request per kind and block */
	private void enqueue(Request r) {
		if(inflight.containsKey(r.key())) return;
		for(Request q : queue) if(q.kind.equals(r.kind) && q.typeId.equals(r.typeId) && q.block == r.block) return;
		queue.add(r);
		signals.add(r);
	}

	/** Returns how many were accepted (voided items count as accepted) */
	public synchronized long insert(ItemStack stack, long amount, boolean simulate, String label) {
		if(amount <= 0) return 0;
		String id = MatterBlocks.typeId(stack);
		TypeEntry entry = types.get(id);
		if(entry != null && !sameType(entry.proto, stack)) return 0; // id collision: refuse rather than merge
		if(entry != null && entry.isFrozen()) return 0; // its data is not where it belongs, nothing more goes in

		long current = entry != null ? entry.count : 0;
		Rule rule = rules.get(id);
		long wanted = amount;
		if(rule != null && rule.max >= 0) wanted = Math.max(0, Math.min(amount, rule.max - current));
		long toVoid = rule != null && rule.voidExcess ? amount - wanted : 0;

		// room: the blocks the type has, plus new blocks while an archiver runs and the buffer is not full
		int newBlocks = archiverOnline ? Math.max(0, MAX_PENDING - pendingTotal) : 0;
		long room = (blocksFor(current) + (long) newBlocks) * ITEMS_PER_BLOCK - current;
		long stored = Math.max(0, Math.min(wanted, room));
		if(stored <= 0 && toVoid <= 0) return 0;
		if(simulate) return stored + toVoid;

		if(stored > 0) {
			if(entry == null) {
				ItemStack proto = stack.copy();
				proto.stackSize = 1;
				entry = new TypeEntry(id, proto);
				entry.label = label;
				types.put(id, entry);
			}
			int before = entry.blocks();
			entry.count += stored;
			for(int b = before; b < entry.blocks(); b++) {
				entry.pending.put(b, now);
				pendingTotal++;
				enqueue(new Request("store", id, b));
			}
			totalItems += stored;
			ops++;
			dirty = true;
		}
		voided += toVoid;
		return stored + toVoid;
	}

	/** Returns how many were taken. Nothing comes out without a running archiver or from a frozen type. */
	public synchronized long extract(ItemStack stack, long amount, boolean simulate) {
		if(amount <= 0 || !archiverOnline) return 0;
		String id = MatterBlocks.typeId(stack);
		TypeEntry entry = types.get(id);
		if(entry == null || entry.count <= 0 || entry.isFrozen() || !sameType(entry.proto, stack)) return 0;
		long take = Math.min(amount, entry.count);
		if(simulate) return take;
		int before = entry.blocks();
		entry.count -= take;
		totalItems -= take;
		ops++;
		release(entry, before);
		if(entry.count <= 0) types.remove(id);
		dirty = true;
		return take;
	}

	/** Blocks above what the count needs now are no longer needed: unconfirmed ones are dropped, stored ones freed */
	private void release(TypeEntry t, int before) {
		for(int b = before - 1; b >= t.blocks(); b--) {
			if(t.pending.remove(b) != null) {
				pendingTotal--;
				dropRequests("store", t.id, b);
			} else {
				dropRequests("verify", t.id, b);
				enqueue(new Request("free", t.id, b));
			}
		}
		if(t.pending.isEmpty()) t.stale = false;
	}

	private void dropRequests(String kind, String typeId, int block) {
		queue.removeIf(r -> r.kind.equals(kind) && r.typeId.equals(typeId) && r.block == block);
		inflight.remove(kind + "|" + blockId(typeId, block));
	}

	public synchronized boolean canAccept(ItemStack stack) {
		return insert(stack, 1, true, "") > 0;
	}

	public synchronized TypeEntry getType(String id) {
		return types.get(id);
	}

	/** A page of the index in insertion order, copies safe to hand to another thread */
	public synchronized List<TypeEntry> snapshotTypes(int offset, int limit) {
		List<TypeEntry> list = new ArrayList<>(Math.max(0, Math.min(limit, types.size() - offset)));
		int i = 0;
		for(TypeEntry t : types.values()) {
			if(i++ < offset) continue;
			if(list.size() >= limit) break;
			list.add(t.snapshot());
		}
		return list;
	}

	public synchronized List<TypeEntry> snapshotTypes() {
		return snapshotTypes(0, Integer.MAX_VALUE);
	}

	/** Requests queued since the last call, to signal OC computers outside the lock */
	public synchronized List<Request> drainSignals() {
		if(signals.isEmpty()) return Collections.emptyList();
		List<Request> list = new ArrayList<>(signals);
		signals.clear();
		return list;
	}

	public synchronized int getLostRevision() {
		return lostRevision;
	}

	/**
	 * Player action: removes every type whose check failed, if the list is still the one the player was shown.
	 * Returns the removed types, null if the list changed meanwhile.
	 */
	public synchronized List<TypeEntry> writeOffLost(int revision) {
		if(revision != lostRevision) return null;
		List<TypeEntry> removed = new ArrayList<>();
		for(TypeEntry t : new ArrayList<>(types.values())) {
			if(!t.verifyFailed) continue;
			removed.add(t.snapshot());
			totalItems -= t.count;
			int before = t.blocks();
			t.count = 0;
			release(t, before); // the program may delete what is left of its data
			types.remove(t.id);
		}
		if(!removed.isEmpty()) { lostRevision++; dirty = true; }
		return removed;
	}

	/*
	 * Program side (OpenComputers thread)
	 */

	/** Next request, or null */
	public synchronized Request pull() {
		while(!queue.isEmpty()) {
			Request r = queue.poll();
			TypeEntry t = types.get(r.typeId);
			if(r.kind.equals("store") && (t == null || !t.pending.containsKey(r.block))) continue;
			if(r.kind.equals("verify") && (t == null || r.block >= t.blocks() || t.pending.containsKey(r.block))) continue;
			if(!r.kind.equals("free")) inflight.put(r.key(), now); // a free needs no answer
			return r;
		}
		return null;
	}

	/** The data of a block the program is asked to store */
	public byte[] blockData(Request r) {
		return MatterBlocks.block(bridgeId, r.typeId, r.block);
	}

	private static int blockNumber(String blockId) {
		int slash = blockId.lastIndexOf('/');
		if(slash < 0) return -1;
		try { return Integer.parseInt(blockId.substring(slash + 1)); } catch(NumberFormatException ex) { return -1; }
	}

	private TypeEntry typeOf(String blockId) {
		int slash = blockId.lastIndexOf('/');
		return slash < 0 ? null : types.get(blockId.substring(0, slash));
	}

	/** The program stored a block */
	public synchronized boolean ack(String blockId) {
		TypeEntry t = typeOf(blockId);
		int block = blockNumber(blockId);
		if(t == null || block < 0 || t.pending.remove(block) == null) return false;
		pendingTotal--;
		inflight.remove("store|" + blockId);
		if(t.pending.isEmpty()) t.stale = false;
		dirty = true;
		return true;
	}

	/** The program hands a stored block back (answer to "verify"). A correct block always unfreezes its type. */
	public synchronized boolean supply(String blockId, byte[] data) {
		TypeEntry t = typeOf(blockId);
		int block = blockNumber(blockId);
		if(t == null || block < 0 || block >= t.blocks() || t.pending.containsKey(block)) return false;
		if(data == null || !Arrays.equals(data, MatterBlocks.block(bridgeId, t.id, block))) {
			// wrong data: frozen, and the check stays handed out until its lease runs out (no tight retry loop)
			if(!t.verifyFailed) { t.verifyFailed = true; failedChecks++; lostRevision++; dirty = true; }
			return false;
		}
		Long asked = inflight.remove("verify|" + blockId);
		verified++;
		if(asked != null) verifyTicks += Math.max(0, now - asked);
		if(t.verifyFailed) { t.verifyFailed = false; lostRevision++; dirty = true; }
		return true;
	}

	public synchronized void setRule(String id, Rule rule) {
		if(rule == null) rules.remove(id); else rules.put(id, rule);
		dirty = true;
	}

	public synchronized Map<String, Rule> getRules() {
		return new HashMap<>(rules);
	}

	public synchronized int getTypeCount() { return types.size(); }
	public synchronized int getPendingBlocks() { return pendingTotal; }
	public synchronized int getQueueSize() { return queue.size(); }
	public synchronized long getStoredBlocks() { long n = 0; for(TypeEntry t : types.values()) n += t.storedBlocks(); return n; }
	public synchronized int getFrozenTypes() { int n = 0; for(TypeEntry t : types.values()) if(t.isFrozen()) n++; return n; }
	public synchronized int getLostTypes() { int n = 0; for(TypeEntry t : types.values()) if(t.verifyFailed) n++; return n; }

	public synchronized boolean isPristine() {
		return types.isEmpty() && rules.isEmpty();
	}

	/*
	 * Persistence. Unconfirmed blocks are handed out again after a load (their data is made from the key, not saved).
	 */

	public synchronized void writeToNBT(NBTTagCompound nbt) {
		nbt.setInteger("format", 2);
		NBTTagList list = new NBTTagList();
		for(TypeEntry t : types.values()) {
			NBTTagCompound tag = new NBTTagCompound();
			t.proto.writeToNBT(tag);
			tag.setLong("bridgeCount", t.count);
			tag.setString("bridgeLabel", t.label);
			tag.setBoolean("bridgeFailed", t.verifyFailed);
			int[] pending = new int[t.pending.size()];
			int i = 0;
			for(int b : t.pending.keySet()) pending[i++] = b;
			tag.setIntArray("bridgePending", pending);
			list.appendTag(tag);
		}
		nbt.setTag("types", list);

		NBTTagList ruleList = new NBTTagList();
		for(Map.Entry<String, Rule> e : rules.entrySet()) {
			NBTTagCompound tag = new NBTTagCompound();
			tag.setString("id", e.getKey());
			tag.setLong("max", e.getValue().max);
			tag.setBoolean("void", e.getValue().voidExcess);
			ruleList.appendTag(tag);
		}
		nbt.setTag("rules", ruleList);

		nbt.setLong("voided", voided);
		nbt.setLong("ops", ops);
		nbt.setLong("verified", verified);
		nbt.setLong("failedChecks", failedChecks);
	}

	public synchronized void readFromNBT(NBTTagCompound nbt) {
		types.clear();
		queue.clear();
		inflight.clear();
		signals.clear();
		pendingTotal = 0;
		totalItems = 0;

		// bridges from before the rework (format 1) had no blocks on any drive yet: everything is handed out as new
		boolean legacy = nbt.getInteger("format") < 2;
		NBTTagList list = nbt.getTagList("types", 10);
		for(int i = 0; i < list.tagCount(); i++) {
			NBTTagCompound tag = list.getCompoundTagAt(i);
			ItemStack proto = ItemStack.loadItemStackFromNBT(tag);
			if(proto == null) continue;
			proto.stackSize = 1;
			String id = MatterBlocks.typeId(proto);
			TypeEntry t = new TypeEntry(id, proto);
			t.count = tag.getLong("bridgeCount");
			t.label = tag.getString("bridgeLabel");
			t.verifyFailed = tag.getBoolean("bridgeFailed");
			if(t.count <= 0) continue;
			if(legacy) {
				for(int b = 0; b < t.blocks(); b++) t.pending.put(b, now);
			} else {
				for(int b : tag.getIntArray("bridgePending")) if(b < t.blocks()) t.pending.put(b, now);
			}
			for(int b : t.pending.keySet()) queue.add(new Request("store", id, b));
			pendingTotal += t.pending.size();
			types.put(id, t);
			totalItems += t.count;
		}

		rules.clear();
		NBTTagList ruleList = nbt.getTagList("rules", 10);
		for(int i = 0; i < ruleList.tagCount(); i++) {
			NBTTagCompound tag = ruleList.getCompoundTagAt(i);
			Rule r = new Rule();
			r.max = tag.getLong("max");
			r.voidExcess = tag.getBoolean("void");
			rules.put(tag.getString("id"), r);
		}

		voided = nbt.getLong("voided");
		ops = nbt.getLong("ops");
		verified = nbt.getLong("verified");
		failedChecks = nbt.getLong("failedChecks");
	}

	/** On the first tick after a load: unconfirmed blocks get fresh timestamps, so they are not stale right away */
	public synchronized void restartClocks(long time) {
		this.now = time;
		this.lastVerify = time;
		for(TypeEntry t : types.values()) for(Map.Entry<Integer, Long> e : t.pending.entrySet()) e.setValue(time);
	}
}
