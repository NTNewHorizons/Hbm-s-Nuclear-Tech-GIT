package com.hbm.handler.mebridge;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.world.World;

/**
 * The state of an ME Data Bridge, independent of AE2 and OpenComputers.
 * <ul>
 * <li>The index (type and count) lives here. Its size in types is limited by the bridge tier.</li>
 * <li>A small hot cache holds patterns. Only resident types can be extracted; uncommitted types must stay resident.</li>
 * <li>New types produce a "commit" request, extraction of a cold type produces a "fetch" request. The archiver program
 * answers them with {@link #ack} and {@link #supply}. Pulled requests are leased: unanswered ones come back.</li>
 * <li>A bug in the program never deletes items: cold and lost types stay listed and counted. Only a player standing at
 * the bridge can write off lost types.</li>
 * </ul>
 * Threads: OC direct callbacks run on the OC executor thread, AE2 and the tile on the server thread. Every public method
 * is synchronized, and nothing that the OC thread can reach touches the world: patterns are generated on the server
 * thread ({@link #insert}, {@link #tick}) and supplied data is checked against a stored hash.
 */
public class BridgeStorage {

	public static class TypeEntry {
		public final String id;
		public final ItemStack proto;
		public String label = "";
		public long count;
		public boolean committed;
		public int size;
		/** sha256 of the pattern, null until generated on the server thread */
		public byte[] hash;
		public long lastUse;
		/** The program could not give the pattern back (missing or corrupted). Cleared by a correct supply. */
		public boolean lost;
		/** Snapshot only */
		public boolean resident;

		public TypeEntry(String id, ItemStack proto) {
			this.id = id;
			this.proto = proto;
		}

		TypeEntry snapshot(boolean resident) {
			TypeEntry t = new TypeEntry(id, proto.copy());
			t.label = label;
			t.count = count;
			t.committed = committed;
			t.size = size;
			t.lost = lost;
			t.resident = resident;
			return t;
		}
	}

	public static class Request {
		public final String kind;
		public final String id;
		public final long time;
		public final String extra;

		public Request(String kind, String id, long time, String extra) {
			this.kind = kind;
			this.id = id;
			this.time = time;
			this.extra = extra;
		}
	}

	public static class Rule {
		public long max = -1;
		public boolean voidExcess;
		/** Max items one player may take per hour, -1 = unlimited */
		public long quota = -1;
		/** Per player overrides of the quota */
		public Map<String, Long> playerQuota = new HashMap<>();

		public long quotaFor(String player) {
			Long q = playerQuota.get(player);
			return q != null ? q : quota;
		}
	}

	public static class LogEntry {
		public final long time;
		public final String actor;
		public final String id;
		public final long delta;

		public LogEntry(long time, String actor, String id, long delta) {
			this.time = time;
			this.actor = actor;
			this.id = id;
			this.delta = delta;
		}
	}

	/** Result of {@link #supply} */
	public static enum SupplyResult {
		OK, UNKNOWN_TYPE, NOT_READY, WRONG_DATA, CACHE_FULL;

		public String key() { return name().toLowerCase(java.util.Locale.US); }
	}

	/** Notified (under the storage lock) whenever a request is queued, used for OC signals */
	public interface RequestListener {
		void onRequest(Request request);
	}

	public RequestListener listener;

	public static final int LOG_SIZE = 256;
	/** Quota window: one hour (72,000 ticks) */
	public static final long QUOTA_WINDOW = 72_000L;
	/** Pulled requests not answered within this time are queued again */
	public static final long LEASE_TICKS = 600L;

	public final int maxTypes;
	public final int cacheBytes;

	private final LinkedHashMap<String, TypeEntry> types = new LinkedHashMap<>();
	/** Resident patterns in LRU order (access order) */
	private final LinkedHashMap<String, Integer> resident = new LinkedHashMap<>(16, 0.75F, true);
	private int residentBytes;
	/** Pattern bytes of uncommitted types, produced on the server thread for the next pull() */
	private final Map<String, byte[]> pendingData = new HashMap<>();

	private final ArrayDeque<Request> queue = new ArrayDeque<>();
	private final Map<String, Long> pendingFetch = new HashMap<>();
	/** "kind|id" -> tick it was pulled */
	private final Map<String, Long> inflight = new HashMap<>();

	private final Map<String, Rule> rules = new HashMap<>();
	private final Map<String, Long> triggers = new HashMap<>();
	private final Map<String, Boolean> triggerFired = new HashMap<>();
	private final Map<String, long[]> quotaUse = new HashMap<>(); // player|id -> {window, amount}

	private final ArrayDeque<LogEntry> log = new ArrayDeque<>();

	/** Server time as of the last tick, readable from the OC thread */
	private volatile long now;
	/** Something persistent changed outside a server-thread call, the tile should mark itself dirty */
	public volatile boolean dirty;

	// statistics
	public long hits;
	public long misses;
	public long commits;
	public long fetches;
	public long fetchLatencySum;
	public long voided;
	public long totalItems;
	/** Insert and extract operations that moved items, for operations per second */
	public long ops;

	public BridgeStorage(int maxTypes, int cacheBytes) {
		this.maxTypes = maxTypes;
		this.cacheBytes = cacheBytes;
	}

	/*
	 * Server thread
	 */

	/** Server tick: generates missing pattern hashes after a load and requeues expired leases. */
	public synchronized void tick(World world) {
		this.now = world.getTotalWorldTime();

		int budget = 64; // patterns generated per tick after a load, spreads the work over a few ticks
		for(TypeEntry t : types.values()) {
			if(t.hash != null && (t.committed || pendingData.containsKey(t.id))) continue;
			if(budget-- <= 0) break;
			byte[] pattern = MatterPatterns.get(world, t.proto);
			t.hash = MatterPatterns.sha256(pattern);
			t.size = pattern.length;
			if(t.label.isEmpty()) t.label = safeLabel(t.proto);
			if(!t.committed) pendingData.put(t.id, pattern);
		}

		Iterator<Map.Entry<String, Long>> it = inflight.entrySet().iterator();
		while(it.hasNext()) {
			Map.Entry<String, Long> e = it.next();
			if(now - e.getValue() < LEASE_TICKS) continue;
			it.remove();
			String[] parts = e.getKey().split("\\|", 2);
			TypeEntry t = types.get(parts[1]);
			if(t == null) continue;
			if(parts[0].equals("commit") && !t.committed) enqueue(new Request("commit", t.id, now, null));
			if(parts[0].equals("fetch") && !resident.containsKey(t.id) && !t.lost && pendingFetch.containsKey(t.id)) enqueue(new Request("fetch", t.id, now, null));
		}
	}

	private static String safeLabel(ItemStack stack) {
		try { return stack.getDisplayName(); } catch(Throwable t) { return MatterPatterns.typeId(stack); }
	}

	/** Same item, metadata and NBT: the id alone is a hash and could in theory collide */
	private static boolean sameType(ItemStack a, ItemStack b) {
		return a.getItem() == b.getItem() && a.getItemDamage() == b.getItemDamage() && ItemStack.areItemStackTagsEqual(a, b);
	}

	/** Returns how many were accepted (voided items count as accepted). {@link #voided} is increased for voided items. */
	public synchronized long insert(World world, ItemStack stack, long amount, boolean simulate, String actor) {
		if(amount <= 0) return 0;
		String id = MatterPatterns.typeId(stack);
		TypeEntry entry = types.get(id);
		if(entry != null && !sameType(entry.proto, stack)) return 0; // id collision: refuse rather than merge
		Rule rule = rules.get(id);

		long room = Long.MAX_VALUE - (entry != null ? entry.count : 0);
		if(rule != null && rule.max >= 0) room = Math.max(0, rule.max - (entry != null ? entry.count : 0));
		long stored = Math.min(amount, room);
		long toVoid = rule != null && rule.voidExcess ? amount - stored : 0;
		if(stored <= 0 && toVoid <= 0) return 0;

		if(entry == null && stored > 0) {
			if(types.size() >= maxTypes) return toVoid > 0 && !simulate ? doVoid(toVoid) : toVoid;
			byte[] pattern = MatterPatterns.get(world, stack);
			if(simulate) return canMakeRoom(pattern.length) ? stored + toVoid : toVoid;
			if(!makeRoom(pattern.length)) return toVoid > 0 ? doVoid(toVoid) : 0; // cache full of uncommitted patterns
			ItemStack proto = stack.copy();
			proto.stackSize = 1;
			entry = new TypeEntry(id, proto);
			entry.size = pattern.length;
			entry.hash = MatterPatterns.sha256(pattern);
			entry.label = safeLabel(proto);
			types.put(id, entry);
			resident.put(id, pattern.length);
			residentBytes += pattern.length;
			pendingData.put(id, pattern);
			enqueue(new Request("commit", id, world.getTotalWorldTime(), null));
		}

		if(simulate) return stored + toVoid;
		if(stored > 0) {
			ops++;
			entry.count += stored;
			entry.lastUse = world.getTotalWorldTime();
			totalItems += stored;
			log(world.getTotalWorldTime(), actor, id, stored);
			checkTrigger(entry, world.getTotalWorldTime());
		}
		if(toVoid > 0) doVoid(toVoid);
		return stored + toVoid;
	}

	private long doVoid(long amount) {
		voided += amount;
		return amount;
	}

	private void enqueue(Request r) {
		queue.add(r);
		if(listener != null) {
			try { listener.onRequest(r); } catch(Throwable t) { }
		}
	}

	/** Returns how many were extracted. Cold types return 0 and request a fetch. */
	public synchronized long extract(World world, ItemStack stack, long amount, boolean simulate, String actor, String player) {
		if(amount <= 0) return 0;
		String id = MatterPatterns.typeId(stack);
		TypeEntry entry = types.get(id);
		if(entry == null || entry.count <= 0 || !sameType(entry.proto, stack)) return 0;

		if(!resident.containsKey(id)) {
			// AE2 simulates before it extracts, so count a miss once per fetch request, not per call
			if(!pendingFetch.containsKey(id) && !entry.lost) misses++;
			requestFetch(id, world.getTotalWorldTime());
			return 0;
		}
		resident.get(id); // touch LRU

		long take = Math.min(amount, entry.count);
		Rule rule = rules.get(id);
		if(rule != null && player != null) {
			long quota = rule.quotaFor(player);
			if(quota >= 0) {
				long window = world.getTotalWorldTime() / QUOTA_WINDOW;
				long[] use = quotaUse.get(player + "|" + id);
				long used = use != null && use[0] == window ? use[1] : 0;
				take = Math.min(take, Math.max(0, quota - used));
				if(take <= 0) return 0;
				if(!simulate) quotaUse.put(player + "|" + id, new long[] {window, used + take});
			}
		}

		if(simulate) return take;
		hits++; // only real extractions of resident types count as hits
		ops++;
		entry.count -= take;
		entry.lastUse = world.getTotalWorldTime();
		totalItems -= take;
		log(world.getTotalWorldTime(), actor, id, -take);
		checkTrigger(entry, world.getTotalWorldTime());
		if(entry.count <= 0) removeType(id);
		return take;
	}

	public synchronized boolean canAcceptNew(ItemStack stack) {
		String id = MatterPatterns.typeId(stack);
		TypeEntry t = types.get(id);
		if(t != null) return sameType(t.proto, stack);
		Rule rule = rules.get(id);
		if(rule != null && rule.voidExcess) return true;
		return types.size() < maxTypes;
	}

	public synchronized TypeEntry getType(String id) {
		return types.get(id);
	}

	/** Copies, safe to hand to another thread */
	public synchronized List<TypeEntry> snapshotTypes() {
		List<TypeEntry> list = new ArrayList<>(types.size());
		for(TypeEntry t : types.values()) list.add(t.snapshot(resident.containsKey(t.id)));
		return list;
	}

	/** Frees cache space for a new pattern by evicting committed patterns (least recently used first). */
	private boolean makeRoom(int needed) {
		if(!canMakeRoom(needed)) return false;
		Iterator<Map.Entry<String, Integer>> it = resident.entrySet().iterator();
		while(residentBytes + needed > cacheBytes && it.hasNext()) {
			Map.Entry<String, Integer> e = it.next();
			TypeEntry t = types.get(e.getKey());
			if(t != null && !t.committed) continue; // uncommitted patterns must stay
			residentBytes -= e.getValue();
			it.remove();
		}
		return residentBytes + needed <= cacheBytes;
	}

	/** Side-effect free: could {@link #makeRoom} succeed? */
	private boolean canMakeRoom(int needed) {
		if(needed > cacheBytes) return false;
		int pinned = 0;
		for(Map.Entry<String, Integer> e : resident.entrySet()) {
			TypeEntry t = types.get(e.getKey());
			if(t != null && !t.committed) pinned += e.getValue();
		}
		return pinned + needed <= cacheBytes;
	}

	private void requestFetch(String id, long time) {
		if(pendingFetch.containsKey(id)) return;
		TypeEntry t = types.get(id);
		if(t != null && t.lost) return; // no point in asking again, the program reported it lost
		pendingFetch.put(id, time);
		enqueue(new Request("fetch", id, time, null));
	}

	private void removeType(String id) {
		types.remove(id);
		Integer size = resident.remove(id);
		if(size != null) residentBytes -= size;
		pendingFetch.remove(id);
		pendingData.remove(id);
		triggerFired.remove(id);
		inflight.remove("commit|" + id);
		inflight.remove("fetch|" + id);
	}

	/** Player action at the bridge: removes every type marked lost. Returns the removed types with their counts. */
	public synchronized List<TypeEntry> writeOffLost() {
		List<TypeEntry> removed = new ArrayList<>();
		for(TypeEntry t : new ArrayList<>(types.values())) {
			if(!t.lost) continue;
			removed.add(t.snapshot(false));
			totalItems -= t.count;
			removeType(t.id);
		}
		if(!removed.isEmpty()) dirty = true;
		return removed;
	}

	/*
	 * Program side (OpenComputers thread)
	 */

	/** Next request, or null. Commit requests whose pattern is not generated yet are kept for later. */
	public synchronized Request pull() {
		int skipped = 0;
		while(!queue.isEmpty() && skipped <= queue.size()) {
			Request r = queue.poll();
			if(r.kind.equals("trigger")) return r;
			TypeEntry t = types.get(r.id);
			if(t == null) continue; // type gone meanwhile
			if(r.kind.equals("commit")) {
				if(t.committed) continue;
				if(!pendingData.containsKey(r.id)) { queue.add(r); skipped++; continue; } // not generated yet after a load
			}
			if(r.kind.equals("fetch") && (resident.containsKey(r.id) || t.lost)) { pendingFetch.remove(r.id); continue; }
			inflight.put(r.kind + "|" + r.id, now);
			return r;
		}
		return null;
	}

	/** Pattern of a type that waits for its commit, null otherwise */
	public synchronized byte[] getCommitData(String id) {
		TypeEntry t = types.get(id);
		if(t == null || t.committed) return null;
		return pendingData.get(id);
	}

	public synchronized boolean ack(String id) {
		TypeEntry t = types.get(id);
		if(t == null || t.committed || !pendingData.containsKey(id)) return false;
		t.committed = true;
		pendingData.remove(id);
		inflight.remove("commit|" + id);
		commits++;
		dirty = true;
		return true;
	}

	/** The program hands a pattern back (fetch answer or prefetch). Data is checked against the stored hash. */
	public synchronized SupplyResult supply(String id, byte[] data) {
		TypeEntry t = types.get(id);
		if(t == null) return SupplyResult.UNKNOWN_TYPE;
		if(resident.containsKey(id)) return SupplyResult.OK;
		if(t.hash == null) return SupplyResult.NOT_READY;
		if(data == null || !Arrays.equals(t.hash, MatterPatterns.sha256(data))) {
			t.lost = true; // corrupted data: the type stays unavailable until the right pattern is supplied
			pendingFetch.remove(id);
			inflight.remove("fetch|" + id);
			dirty = true;
			return SupplyResult.WRONG_DATA;
		}
		if(!makeRoom(data.length)) return SupplyResult.CACHE_FULL; // temporary: try again later, the data is fine
		boolean wasLost = t.lost;
		t.lost = false;
		resident.put(id, data.length);
		residentBytes += data.length;
		inflight.remove("fetch|" + id);
		Long start = pendingFetch.remove(id);
		if(start != null) {
			fetches++;
			fetchLatencySum += Math.max(0, now - start);
		}
		if(wasLost) dirty = true;
		return SupplyResult.OK;
	}

	/** The program reports that it cannot find a pattern. The type stays listed but unavailable until restored. */
	public synchronized boolean reportLost(String id) {
		TypeEntry t = types.get(id);
		if(t == null) return false;
		t.lost = true;
		pendingFetch.remove(id);
		inflight.remove("fetch|" + id);
		dirty = true;
		return true;
	}

	public synchronized boolean isResident(String id) {
		return resident.containsKey(id);
	}

	public synchronized void setRule(String id, Rule rule) {
		if(rule == null) rules.remove(id); else rules.put(id, rule);
		dirty = true;
	}

	public synchronized Map<String, Rule> getRules() {
		return new HashMap<>(rules);
	}

	public synchronized void setTrigger(String id, long below) {
		if(below < 0) { triggers.remove(id); triggerFired.remove(id); } else triggers.put(id, below);
		dirty = true;
	}

	public synchronized Map<String, Long> getTriggers() {
		return new HashMap<>(triggers);
	}

	private void checkTrigger(TypeEntry entry, long time) {
		Long below = triggers.get(entry.id);
		if(below == null) return;
		boolean low = entry.count < below;
		Boolean fired = triggerFired.get(entry.id);
		if(low && (fired == null || !fired)) {
			triggerFired.put(entry.id, true);
			enqueue(new Request("trigger", entry.id, time, String.valueOf(entry.count)));
		} else if(!low) {
			triggerFired.put(entry.id, false);
		}
	}

	private void log(long time, String actor, String id, long delta) {
		log.addLast(new LogEntry(time, actor, id, delta));
		while(log.size() > LOG_SIZE) log.removeFirst();
	}

	public synchronized List<LogEntry> getLog(int n) {
		List<LogEntry> list = new ArrayList<>(log);
		return new ArrayList<>(list.subList(Math.max(0, list.size() - n), list.size()));
	}

	public synchronized int getTypeCount() { return types.size(); }
	public synchronized int getResidentBytes() { return residentBytes; }
	public synchronized int getQueueSize() { return queue.size(); }
	public synchronized int getPendingCommits() { int n = 0; for(TypeEntry t : types.values()) if(!t.committed) n++; return n; }
	public synchronized int getPendingFetches() { return pendingFetch.size(); }
	public synchronized int getLostTypes() { int n = 0; for(TypeEntry t : types.values()) if(t.lost) n++; return n; }

	/** Average pattern size, i.e. what a naive archiver pays per type */
	public synchronized long getBytesPerType() {
		if(types.isEmpty()) return 0;
		long sum = 0;
		for(TypeEntry t : types.values()) sum += t.size;
		return sum / types.size();
	}

	/*
	 * Persistence. Resident patterns are not saved: committed types come back cold and must be fetched again,
	 * uncommitted types are regenerated on the next server tick and requested again.
	 */

	public synchronized void writeToNBT(NBTTagCompound nbt) {
		NBTTagList list = new NBTTagList();
		for(TypeEntry t : types.values()) {
			NBTTagCompound tag = new NBTTagCompound();
			t.proto.writeToNBT(tag);
			tag.setLong("bridgeCount", t.count);
			tag.setBoolean("bridgeCommitted", t.committed);
			tag.setInteger("bridgeSize", t.size);
			tag.setBoolean("bridgeLost", t.lost);
			if(t.hash != null) tag.setByteArray("bridgeHash", t.hash);
			list.appendTag(tag);
		}
		nbt.setTag("types", list);

		NBTTagList ruleList = new NBTTagList();
		for(Map.Entry<String, Rule> e : rules.entrySet()) {
			NBTTagCompound tag = new NBTTagCompound();
			tag.setString("id", e.getKey());
			tag.setLong("max", e.getValue().max);
			tag.setBoolean("void", e.getValue().voidExcess);
			tag.setLong("quota", e.getValue().quota);
			NBTTagCompound pq = new NBTTagCompound();
			for(Map.Entry<String, Long> q : e.getValue().playerQuota.entrySet()) pq.setLong(q.getKey(), q.getValue());
			tag.setTag("playerQuota", pq);
			ruleList.appendTag(tag);
		}
		nbt.setTag("rules", ruleList);

		NBTTagList trigList = new NBTTagList();
		for(Map.Entry<String, Long> e : triggers.entrySet()) {
			NBTTagCompound tag = new NBTTagCompound();
			tag.setString("id", e.getKey());
			tag.setLong("below", e.getValue());
			trigList.appendTag(tag);
		}
		nbt.setTag("triggers", trigList);

		NBTTagList quotaList = new NBTTagList();
		for(Map.Entry<String, long[]> e : quotaUse.entrySet()) {
			NBTTagCompound tag = new NBTTagCompound();
			tag.setString("key", e.getKey());
			tag.setLong("window", e.getValue()[0]);
			tag.setLong("amount", e.getValue()[1]);
			quotaList.appendTag(tag);
		}
		nbt.setTag("quotaUse", quotaList);

		nbt.setLong("hits", hits);
		nbt.setLong("misses", misses);
		nbt.setLong("commits", commits);
		nbt.setLong("fetches", fetches);
		nbt.setLong("fetchLatencySum", fetchLatencySum);
		nbt.setLong("voided", voided);
		nbt.setLong("ops", ops);
	}

	public synchronized void readFromNBT(NBTTagCompound nbt) {
		types.clear();
		resident.clear();
		residentBytes = 0;
		pendingData.clear();
		queue.clear();
		pendingFetch.clear();
		inflight.clear();
		totalItems = 0;

		NBTTagList list = nbt.getTagList("types", 10);
		for(int i = 0; i < list.tagCount(); i++) {
			NBTTagCompound tag = list.getCompoundTagAt(i);
			ItemStack proto = ItemStack.loadItemStackFromNBT(tag);
			if(proto == null) continue;
			proto.stackSize = 1;
			String id = MatterPatterns.typeId(proto);
			TypeEntry t = new TypeEntry(id, proto);
			t.count = tag.getLong("bridgeCount");
			t.committed = tag.getBoolean("bridgeCommitted");
			t.size = tag.getInteger("bridgeSize");
			t.lost = tag.getBoolean("bridgeLost");
			if(tag.hasKey("bridgeHash")) t.hash = tag.getByteArray("bridgeHash");
			types.put(id, t);
			totalItems += t.count;
			if(!t.committed) {
				// uncommitted patterns stay pinned; the data is regenerated on the server thread before it is pulled
				resident.put(id, t.size);
				residentBytes += t.size;
				queue.add(new Request("commit", id, 0, null));
			}
		}

		rules.clear();
		NBTTagList ruleList = nbt.getTagList("rules", 10);
		for(int i = 0; i < ruleList.tagCount(); i++) {
			NBTTagCompound tag = ruleList.getCompoundTagAt(i);
			Rule r = new Rule();
			r.max = tag.getLong("max");
			r.voidExcess = tag.getBoolean("void");
			r.quota = tag.getLong("quota");
			NBTTagCompound pq = tag.getCompoundTag("playerQuota");
			for(Object key : pq.func_150296_c()) r.playerQuota.put((String) key, pq.getLong((String) key));
			rules.put(tag.getString("id"), r);
		}

		triggers.clear();
		NBTTagList trigList = nbt.getTagList("triggers", 10);
		for(int i = 0; i < trigList.tagCount(); i++) {
			NBTTagCompound tag = trigList.getCompoundTagAt(i);
			triggers.put(tag.getString("id"), tag.getLong("below"));
		}

		quotaUse.clear();
		NBTTagList quotaList = nbt.getTagList("quotaUse", 10);
		for(int i = 0; i < quotaList.tagCount(); i++) {
			NBTTagCompound tag = quotaList.getCompoundTagAt(i);
			quotaUse.put(tag.getString("key"), new long[] {tag.getLong("window"), tag.getLong("amount")});
		}

		hits = nbt.getLong("hits");
		misses = nbt.getLong("misses");
		commits = nbt.getLong("commits");
		fetches = nbt.getLong("fetches");
		fetchLatencySum = nbt.getLong("fetchLatencySum");
		voided = nbt.getLong("voided");
		ops = nbt.getLong("ops");
	}

	public synchronized boolean isEmpty() {
		return types.isEmpty();
	}
}
