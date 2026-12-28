package com.hbm.handler.mebridge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.TreeSet;

import com.hbm.config.ElectronicsConfig;
import com.hbm.util.InventoryUtil;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;

/**
 * The state of an ME Data Bridge, independent of AE2 and OpenComputers. The bridge is only a connector: the capacity is
 * the drive space of the archiver program.
 * <ul>
 * <li>The items of a type are kept as data blocks of {@link #BLOCK_BYTES}, one per {@link #itemsPerBlock} items (at
 * least one per type). The bridge hands new blocks to the program ("store"), the program confirms them with ack().
 * Blocks no longer needed are released ("free") until the program confirms the deletion with freed(). A block id is
 * never used twice: a program that is late with an old request cannot touch the block that took its place.</li>
 * <li>Now and then the bridge asks for a random stored block back ("verify"). A wrong or missing answer freezes the type:
 * its items stay listed and counted but cannot be taken out until that very block comes back.</li>
 * <li>At most {@link #MAX_PENDING} blocks wait for their ack. A type whose blocks are not confirmed within
 * {@link #STALE_TICKS} is frozen until they are: the bridge's buffer is no storage. New items are only taken while an
 * archiver runs, and items only come out while one runs.</li>
 * <li>A "free" is only handed out once the smaller count is in the world save: after a crash the bridge never expects a
 * block it had deleted.</li>
 * <li>A bug in the program never deletes items. Only a player at the bridge can write off the items of lost blocks.</li>
 * </ul>
 * Threads: OC direct callbacks run on the OC executor thread, AE2 and the tile on the server thread. Every public
 * method is synchronized and nothing here touches the world. The tile sends the OC signals ({@link #takeSignal}).
 */
public class BridgeStorage {

	/** Bytes of one data block, see MatterBlocks.block for its layout */
	public static final int BLOCK_BYTES = MatterBlocks.BLOCK_BYTES;
	/** Items one data block holds: the balance knob of the bridge (an AE2 cell holds 8 items per byte) */
	public static long itemsPerBlock() {
		return Math.max(1, ElectronicsConfig.meBridgeItemsPerBlock);
	}

	/** Blocks that may wait for their ack */
	public static final int MAX_PENDING = 128;
	/** With this many deletions not confirmed the bridge takes no new blocks, the list is kept in memory and in the save */
	public static final int MAX_OPEN_FREES = 65_536;
	public static final int MAX_RULES = 1_024;
	/** Longest text a program or an item can put into the save (NBT cannot write more than 64 KB in one string) */
	public static final int MAX_TEXT = 256;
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
		/** Blocks whose check failed: the type is frozen until every one of them came back */
		public final TreeSet<Integer> failed = new TreeSet<>();
		/** After a write-off: blocks that did not prove yet that they are still there, the type is frozen until then */
		final TreeSet<Integer> unchecked = new TreeSet<>();
		private boolean checking;
		/** Unconfirmed blocks the program has seen: it may have written them already */
		final TreeSet<Integer> handedOut = new TreeSet<>();
		/** First block number -> allocation of the blocks from there on (up to the next entry) */
		final TreeMap<Integer, Long> allocations = new TreeMap<>();
		/** Blocks were released since the last allocation, the next new block needs a new one */
		boolean released;
		/** Unconfirmed blocks are older than STALE_TICKS (worked out every tick) */
		public boolean stale;
		/** All blocks are stored again after a migration: frozen until every one is confirmed */
		public boolean migrating;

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

		long allocationOf(int block) {
			Map.Entry<Integer, Long> e = allocations.floorEntry(block);
			return e != null ? e.getValue() : 0;
		}

		public boolean isFrozen() {
			return !failed.isEmpty() || stale || migrating || checking;
		}

		void setChecked(int block) {
			unchecked.remove(block);
			checking = !unchecked.isEmpty();
		}

		TypeEntry snapshot() {
			TypeEntry t = new TypeEntry(id, proto);
			t.label = label;
			t.count = count;
			t.pending.putAll(pending);
			t.failed.addAll(failed);
			t.stale = stale;
			t.migrating = migrating;
			t.checking = checking;
			return t;
		}
	}

	public static int blocksFor(long count) {
		return blocksFor(count, itemsPerBlock());
	}

	private static int blocksFor(long count, long perBlock) {
		return count <= 0 ? 0 : (int) Math.min(Integer.MAX_VALUE, (count + perBlock - 1) / perBlock);
	}

	/** A request for the program: kind "store", "free" or "verify" of one block */
	public static class Request {
		public final String kind;
		public final String typeId;
		public final int block;
		public final long allocation;

		public Request(String kind, String typeId, int block, long allocation) {
			this.kind = kind;
			this.typeId = typeId;
			this.block = block;
			this.allocation = allocation;
		}

		/** What the program sees: "<type id>/<block number>.<allocation>" */
		public String blockId() {
			return BridgeStorage.blockId(typeId, block, allocation);
		}

		String key() {
			return kind + "|" + blockId();
		}
	}

	/** Allocation 0 is a block from before allocations were numbered, archives have it without a suffix */
	public static String blockId(String typeId, int block, long allocation) {
		return typeId + "/" + block + (allocation > 0 ? "." + allocation : "");
	}

	private static class Lease {
		final Request request;
		final long since;

		Lease(Request request, long since) {
			this.request = request;
			this.since = since;
		}
	}

	public static class Rule {
		public long max = -1;
		public boolean voidExcess;
	}

	public final String bridgeId;
	private final LinkedHashMap<String, TypeEntry> types = new LinkedHashMap<>();
	/** By request key, in the order they are handed out */
	private final LinkedHashMap<String, Request> queue = new LinkedHashMap<>();
	/** Checks wait apart from the other requests and take turns with them, so a backlog cannot hold them up */
	private final LinkedHashMap<String, Request> checks = new LinkedHashMap<>();
	private boolean checkServed;
	/** Frees that wait until the save has the smaller count, the first savedFrees of them are done waiting */
	private final List<Request> heldFrees = new ArrayList<>();
	private int savedFrees;
	/** Frees not confirmed yet, held ones included */
	private int openFrees;
	/** By request key: handed out, not answered yet */
	private final LinkedHashMap<String, Lease> inflight = new LinkedHashMap<>();
	private final Map<String, Rule> rules = new HashMap<>();
	/** A pull() found nothing since the last signal: the next request wakes the computers up, once */
	private boolean waiting = true;
	private boolean signal;
	private final Random rand = new Random();
	private int pendingTotal;
	private long lastAllocation;
	private long lastVerify;

	/** An archiver asked for work recently (set by the tile) */
	public volatile boolean archiverOnline;
	/** Server time as of the last tick, readable from the OC thread */
	private volatile long now;
	/** Something persistent changed since the last save */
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

		if(savedFrees > 0) {
			List<Request> saved = heldFrees.subList(0, savedFrees);
			for(Request r : saved) enqueue(r);
			saved.clear();
			savedFrees = 0;
		}

		Iterator<Lease> it = inflight.values().iterator();
		List<Request> again = new ArrayList<>();
		while(it.hasNext()) {
			Lease lease = it.next();
			Request r = lease.request;
			boolean verify = r.kind.equals("verify");
			if(now - lease.since < (verify ? VERIFY_TICKS : LEASE_TICKS)) continue;
			it.remove();
			again.add(r);
			// no answer: only counts while an archiver runs (a stopped one cannot answer anyway)
			if(verify && archiverOnline) fail(types.get(r.typeId), r.block);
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

	private void fail(TypeEntry t, int block) {
		t.setChecked(block);
		if(t.failed.isEmpty()) lostRevision++;
		if(t.failed.add(block)) { failedChecks++; dirty = true; }
	}

	private static Request request(String kind, TypeEntry t, int block) {
		return new Request(kind, t.id, block, t.allocationOf(block));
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
				if(n++ == pick) { enqueue(request("verify", t, b)); return; }
			}
			return;
		}
	}

	static boolean sameType(ItemStack a, ItemStack b) {
		return InventoryUtil.doesStackDataMatch(a, b);
	}

	/** One queued or handed out request per kind and block */
	private boolean enqueue(Request r) {
		String key = r.key();
		LinkedHashMap<String, Request> list = r.kind.equals("verify") ? checks : queue;
		if(inflight.containsKey(key) || list.containsKey(key)) return false;
		list.put(key, r);
		if(waiting) {
			waiting = false;
			signal = true;
		}
		return true;
	}

	/** Returns how many were accepted (voided items count as accepted) */
	public synchronized long insert(ItemStack stack, long amount, boolean simulate, String label) {
		if(amount <= 0 || !archiverOnline) return 0;
		String id = MatterBlocks.typeId(stack);
		TypeEntry entry = types.get(id);
		if(entry != null && !sameType(entry.proto, stack)) return 0; // id collision: refuse rather than merge
		if(entry != null && entry.isFrozen()) return 0; // its data is not where it belongs, nothing more goes in

		long current = entry != null ? entry.count : 0;
		Rule rule = rules.get(id);
		long wanted = amount;
		if(rule != null && rule.max >= 0) wanted = Math.max(0, Math.min(amount, rule.max - current));
		// room: the blocks the type has, plus new blocks while the buffer is not full
		int newBlocks = openFrees >= MAX_OPEN_FREES ? 0 : Math.max(0, MAX_PENDING - pendingTotal);
		long room = Math.min(Integer.MAX_VALUE, blocksFor(current) + (long) newBlocks) * itemsPerBlock() - current;
		long stored = Math.max(0, Math.min(wanted, room));
		long toVoid = rule != null && rule.voidExcess && stored == wanted ? amount - wanted : 0; // only what is over the limit, not what has no room
		if(stored <= 0 && toVoid <= 0) return 0;
		if(simulate) return stored + toVoid;

		if(stored > 0) {
			if(entry == null) {
				ItemStack proto = stack.copy();
				proto.stackSize = 1;
				entry = new TypeEntry(id, proto);
				entry.label = label.length() > MAX_TEXT ? label.substring(0, MAX_TEXT) : label;
				types.put(id, entry);
			}
			int before = entry.blocks();
			entry.count += stored;
			if(entry.blocks() > before && (entry.released || entry.allocations.isEmpty())) {
				entry.allocations.put(before, ++lastAllocation);
				entry.released = false;
			}
			for(int b = before; b < entry.blocks(); b++) {
				entry.pending.put(b, now);
				pendingTotal++;
				enqueue(request("store", entry, b));
			}
			totalItems += stored;
			ops++;
			dirty = true;
		}
		voided += toVoid;
		return stored + toVoid;
	}

	/** Returns how many were taken. Nothing comes out without a running archiver or from a frozen type. */
	public synchronized long extract(String id, ItemStack stack, long amount, boolean simulate) {
		if(amount <= 0 || !archiverOnline) return 0;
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

	/** Blocks above what the count needs now are no longer needed: freed, unless the program never saw them */
	private void release(TypeEntry t, int before) {
		for(int b = before - 1; b >= t.blocks(); b--) {
			boolean pending = t.pending.remove(b) != null;
			if(pending) pendingTotal--;
			cancel(request(pending ? "store" : "verify", t, b));
			t.setChecked(b);
			if(t.handedOut.remove(b) || !pending) {
				heldFrees.add(request("free", t, b));
				openFrees++;
			}
			t.released = true;
		}
		t.allocations.tailMap(t.blocks(), true).clear();
		if(t.pending.isEmpty()) t.stale = false;
	}

	private void cancel(Request r) {
		String key = r.key();
		queue.remove(key);
		checks.remove(key);
		inflight.remove(key);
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

	/** Whether there is new work for computers that found nothing to do */
	public synchronized boolean takeSignal() {
		boolean s = signal;
		signal = false;
		return s;
	}

	public synchronized int getLostRevision() {
		return lostRevision;
	}

	/**
	 * Player action: removes the items of every block whose check failed, if the list is still the one the player was
	 * shown. The rest of such a type stays frozen until each of its blocks came back once, so nobody can take out items
	 * whose data is gone too. Returns the types with the number of items removed, null if the list changed meanwhile.
	 */
	public synchronized List<TypeEntry> writeOffLost(int revision) {
		if(revision != lostRevision) return null;
		List<TypeEntry> removed = new ArrayList<>();
		for(TypeEntry t : new ArrayList<>(types.values())) {
			if(t.failed.isEmpty()) continue;
			TypeEntry lost = t.snapshot();
			lost.count = 0;
			for(int b : lost.failed) {
				lost.count += Math.min(itemsPerBlock(), t.count - b * itemsPerBlock());
				cancel(request("verify", t, b));
			}
			removed.add(lost);
			t.failed.clear();
			int before = t.blocks();
			t.count -= lost.count;
			totalItems -= lost.count;
			release(t, before); // blocks are numbered without gaps: the last ones go, the lost ones are stored again
			if(t.count <= 0) {
				types.remove(t.id);
				continue;
			}
			for(int b : lost.failed.headSet(t.blocks())) {
				t.pending.put(b, now);
				pendingTotal++;
				enqueue(request("store", t, b));
			}
			if(t.unchecked.isEmpty()) for(int b = 0; b < t.blocks(); b++) if(!t.pending.containsKey(b)) t.unchecked.add(b);
			t.checking = !t.unchecked.isEmpty();
			for(int b : t.unchecked) enqueue(request("verify", t, b));
		}
		if(!removed.isEmpty()) { lostRevision++; dirty = true; }
		return removed;
	}

	/*
	 * Program side (OpenComputers thread)
	 */

	/** Next request, or null */
	public synchronized Request pull() {
		checkServed = !checks.isEmpty() && (!checkServed || queue.isEmpty());
		Iterator<Request> it = (checkServed ? checks : queue).values().iterator();
		if(!it.hasNext()) {
			waiting = true;
			return null;
		}
		Request r = it.next();
		it.remove();
		inflight.put(r.key(), new Lease(r, now));
		if(r.kind.equals("store")) types.get(r.typeId).handedOut.add(r.block);
		return r;
	}

	/** The data of a block the program is asked to store */
	public byte[] blockData(Request r) {
		return MatterBlocks.block(bridgeId, r.typeId, r.block);
	}

	/** The block an id stands for, null if it is not (or no longer) part of the storage */
	private Request resolve(String kind, String blockId) {
		int slash = blockId.lastIndexOf('/');
		TypeEntry t = slash < 0 ? null : types.get(blockId.substring(0, slash));
		if(t == null) return null;
		int dot = blockId.indexOf('.', slash);
		int block;
		try { block = Integer.parseInt(blockId.substring(slash + 1, dot < 0 ? blockId.length() : dot)); } catch(NumberFormatException ex) { return null; }
		if(block < 0 || block >= t.blocks()) return null;
		Request r = request(kind, t, block);
		return r.blockId().equals(blockId) ? r : null;
	}

	/**
	 * The program stored a block it got from pull(). False: the block is not needed any more and the program should
	 * delete it (or it never got the block).
	 */
	public synchronized boolean ack(String blockId) {
		Request r = resolve("store", blockId);
		if(r == null) return false;
		TypeEntry t = types.get(r.typeId);
		if(!t.pending.containsKey(r.block)) return true; // confirmed before
		if(!t.handedOut.remove(r.block)) return false;
		t.pending.remove(r.block);
		pendingTotal--;
		queue.remove(r.key());
		inflight.remove(r.key());
		if(t.pending.isEmpty()) t.stale = t.migrating = false;
		dirty = true;
		return true;
	}

	/** The program deleted a block of a "free" request, until then the request is handed out again */
	public synchronized boolean freed(String blockId) {
		String key = "free|" + blockId;
		if(inflight.remove(key) == null && queue.remove(key) == null) return false;
		openFrees--;
		dirty = true;
		return true;
	}

	/** The program hands a stored block back (answer to "verify"). A type unfreezes once all its failed blocks came back. */
	public synchronized boolean supply(String blockId, byte[] data) {
		Request r = resolve("verify", blockId);
		if(r == null) return false;
		TypeEntry t = types.get(r.typeId);
		if(t.pending.containsKey(r.block)) return false;
		if(data == null || !Arrays.equals(data, MatterBlocks.block(bridgeId, t.id, r.block))) {
			// wrong data: frozen, and the check stays handed out until its lease runs out (no tight retry loop)
			fail(t, r.block);
			enqueue(r);
			return false;
		}
		Lease asked = inflight.remove(r.key());
		checks.remove(r.key());
		t.setChecked(r.block);
		verified++;
		if(asked != null) verifyTicks += Math.max(0, now - asked.since);
		if(t.failed.remove(r.block) && t.failed.isEmpty()) lostRevision++;
		dirty = true;
		return true;
	}

	/** False: the id is too long or there are too many rules */
	public synchronized boolean setRule(String id, Rule rule) {
		if(rule == null) {
			rules.remove(id);
		} else {
			if(id.length() > MAX_TEXT || !rules.containsKey(id) && rules.size() >= MAX_RULES) return false;
			rules.put(id, rule);
		}
		dirty = true;
		return true;
	}

	public synchronized void clearRules() {
		rules.clear();
		dirty = true;
	}

	public synchronized boolean hasRules() {
		return !rules.isEmpty();
	}

	public synchronized Map<String, Rule> getRules() {
		return new HashMap<>(rules);
	}

	public synchronized int getTypeCount() { return types.size(); }
	public synchronized int getPendingBlocks() { return pendingTotal; }
	public synchronized int getQueueSize() { return queue.size() + checks.size(); }
	public synchronized long getStoredBlocks() { long n = 0; for(TypeEntry t : types.values()) n += t.storedBlocks(); return n; }
	public synchronized int getFrozenTypes() { int n = 0; for(TypeEntry t : types.values()) if(t.isFrozen()) n++; return n; }
	public synchronized int getLostTypes() { int n = 0; for(TypeEntry t : types.values()) if(!t.failed.isEmpty()) n++; return n; }

	public synchronized boolean isPristine() {
		return types.isEmpty() && rules.isEmpty() && openFrees == 0;
	}

	private List<Request> listFrees() {
		List<Request> list = new ArrayList<>(heldFrees);
		for(Lease l : inflight.values()) if(l.request.kind.equals("free")) list.add(l.request);
		for(Request r : queue.values()) if(r.kind.equals("free")) list.add(r);
		return list;
	}

	/*
	 * Persistence. Unconfirmed blocks and unfinished frees are handed out again after a load (block data is made from the key, not saved).
	 */

	private static int[] toArray(java.util.Collection<Integer> blocks) {
		int[] array = new int[blocks.size()];
		int i = 0;
		for(int b : blocks) array[i++] = b;
		return array;
	}

	public synchronized void writeToNBT(NBTTagCompound nbt) {
		dirty = false;
		nbt.setInteger("format", 4);
		nbt.setLong("itemsPerBlock", itemsPerBlock());
		nbt.setLong("lastAllocation", lastAllocation);
		NBTTagList list = new NBTTagList();
		for(TypeEntry t : types.values()) {
			NBTTagCompound tag = new NBTTagCompound();
			t.proto.writeToNBT(tag);
			tag.setLong("bridgeCount", t.count);
			tag.setString("bridgeLabel", t.label);
			tag.setIntArray("bridgeFailedBlocks", toArray(t.failed));
			tag.setIntArray("bridgePending", toArray(t.pending.keySet()));
			tag.setBoolean("bridgeMigrating", t.migrating);
			tag.setIntArray("bridgeUnchecked", toArray(t.unchecked));
			NBTTagList allocations = new NBTTagList();
			for(Map.Entry<Integer, Long> e : t.allocations.entrySet()) {
				NBTTagCompound a = new NBTTagCompound();
				a.setInteger("from", e.getKey());
				a.setLong("id", e.getValue());
				allocations.appendTag(a);
			}
			tag.setTag("bridgeAllocations", allocations);
			list.appendTag(tag);
		}
		nbt.setTag("types", list);

		Map<String, List<Integer>> frees = new LinkedHashMap<>();
		for(Request r : listFrees()) frees.computeIfAbsent(r.allocation + "|" + r.typeId, k -> new ArrayList<>()).add(r.block);
		NBTTagList freeList = new NBTTagList();
		for(Map.Entry<String, List<Integer>> e : frees.entrySet()) {
			int bar = e.getKey().indexOf('|');
			NBTTagCompound tag = new NBTTagCompound();
			tag.setLong("allocation", Long.parseLong(e.getKey().substring(0, bar)));
			tag.setString("id", e.getKey().substring(bar + 1));
			tag.setIntArray("blocks", toArray(e.getValue()));
			freeList.appendTag(tag);
		}
		nbt.setTag("frees", freeList);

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
		nbt.setLong("verifyTicks", verifyTicks);
		nbt.setLong("failedChecks", failedChecks);
		savedFrees = heldFrees.size(); // handed out from the next tick on, when the file is written
	}

	public synchronized void readFromNBT(NBTTagCompound nbt) {
		types.clear();
		queue.clear();
		checks.clear();
		heldFrees.clear();
		inflight.clear();
		waiting = true;
		signal = false;
		savedFrees = openFrees = 0;
		pendingTotal = 0;
		totalItems = 0;

		// blocks from before format 4 have another layout, and the number of items is part of a block: when either
		// changed, the old blocks are freed and everything is handed out as new (format 1 had no blocks on drives yet)
		int format = nbt.getInteger("format");
		long oldPerBlock = format < 4 ? 1024 : Math.max(1, nbt.getLong("itemsPerBlock"));
		boolean migrate = format < 4 || oldPerBlock != itemsPerBlock();
		lastAllocation = nbt.getLong("lastAllocation");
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
			if(t.count <= 0) continue;
			NBTTagList allocations = tag.getTagList("bridgeAllocations", 10);
			for(int j = 0; j < allocations.tagCount(); j++) {
				NBTTagCompound a = allocations.getCompoundTagAt(j);
				t.allocations.put(a.getInteger("from"), a.getLong("id"));
			}
			if(t.allocations.isEmpty()) t.allocations.put(0, 0L);
			t.released = true;
			if(migrate) {
				if(format >= 2) for(int b = 0; b < blocksFor(t.count, oldPerBlock); b++) if(enqueue(request("free", t, b))) openFrees++;
				t.allocations.clear();
				t.allocations.put(0, ++lastAllocation);
				for(int b = 0; b < t.blocks(); b++) t.pending.put(b, now);
				t.migrating = true;
				dirty = true;
			} else {
				for(int b : tag.getIntArray("bridgePending")) if(b < t.blocks()) t.pending.put(b, now);
				t.migrating = tag.getBoolean("bridgeMigrating") && !t.pending.isEmpty();
				t.handedOut.addAll(t.pending.keySet()); // not known any more, a needless free does no harm
				for(int b : tag.getIntArray("bridgeFailedBlocks")) if(b < t.blocks() && !t.pending.containsKey(b)) t.failed.add(b);
				for(int b : tag.getIntArray("bridgeUnchecked")) if(b < t.blocks() && !t.pending.containsKey(b)) t.unchecked.add(b);
				t.checking = !t.unchecked.isEmpty();
			}
			pendingTotal += t.pending.size();
			types.put(id, t);
			totalItems += t.count;
		}

		NBTTagList freeList = nbt.getTagList("frees", 10);
		for(int i = 0; i < freeList.tagCount(); i++) {
			NBTTagCompound tag = freeList.getCompoundTagAt(i);
			for(int b : tag.getIntArray("blocks")) if(enqueue(new Request("free", tag.getString("id"), b, tag.getLong("allocation")))) openFrees++;
		}
		// after all frees, so a migration has room on the drives
		for(TypeEntry t : types.values()) {
			for(int b : t.pending.keySet()) enqueue(request("store", t, b));
			for(int b : t.unchecked) enqueue(request("verify", t, b));
			for(int b : t.failed) enqueue(request("verify", t, b));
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
		// older saves have no answer times: start the average over
		verified = nbt.hasKey("verifyTicks") ? nbt.getLong("verified") : 0;
		verifyTicks = nbt.getLong("verifyTicks");
		failedChecks = nbt.getLong("failedChecks");
	}

	/** On the first tick after a load: unconfirmed blocks get fresh timestamps, so they are not stale right away */
	public synchronized void restartClocks(long time) {
		this.now = time;
		this.lastVerify = time;
		for(TypeEntry t : types.values()) for(Map.Entry<Integer, Long> e : t.pending.entrySet()) e.setValue(time);
	}
}
