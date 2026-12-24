package com.hbm.handler.mebridge;

import java.lang.ref.WeakReference;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.common.registry.GameRegistry.UniqueIdentifier;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTBase;
import net.minecraft.nbt.NBTTagByteArray;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagIntArray;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;

/**
 * The data blocks of the ME Data Bridge: the bytes an OC archiver has to keep on its drives for the items it stores.
 * A block is 1 KB with a fixed layout (see {@link #block}). Most of it repeats: between the blocks of a type, between
 * the types of an item and the items of a mod, and between bridges. Only a small part is unique noise. So a simple
 * archiver that keeps every block as it is fills its drives fast, and a smart one that keeps every shared part once
 * holds up to 6 times more; the noise is the floor no code can go below. Everything comes from a secret world key:
 * a block can be rebuilt from what was stored, never made up.
 */
public class MatterBlocks {

	private static volatile byte[] cachedKey;
	/** Weak, so a closed world is not kept in memory */
	private static WeakReference<World> cachedKeyWorld = new WeakReference<>(null);

	/** Stable id of an item type: registry name, meta and a hash of the NBT */
	public static String typeId(ItemStack stack) {
		UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(stack.getItem());
		String name = uid != null ? uid.modId + ":" + uid.name : String.valueOf(Item.getIdFromItem(stack.getItem()));
		String id = name + "@" + stack.getItemDamage();
		if(stack.hasTagCompound()) {
			byte[] hash = sha256(canonical(stack.stackTagCompound).getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder("#");
			for(int i = 0; i < 8; i++) hex.append(String.format("%02x", hash[i]));
			id += hex;
		}
		return id;
	}

	/**
	 * NBT as text with sorted keys, so equal tags always give the same id regardless of insertion order. Every value is
	 * written in full and with its length (toString() of a byte array is only "[N bytes]").
	 */
	public static String canonical(NBTBase tag) {
		if(tag instanceof NBTTagCompound) {
			NBTTagCompound c = (NBTTagCompound) tag;
			List<String> keys = new ArrayList<>();
			for(Object k : c.func_150296_c()) keys.add((String) k);
			Collections.sort(keys);
			StringBuilder sb = new StringBuilder("{");
			for(String k : keys) sb.append(k).append(':').append(canonical(c.getTag(k))).append(',');
			return sb.append('}').toString();
		}
		if(tag instanceof NBTTagList) {
			StringBuilder sb = new StringBuilder("[");
			for(Object o : ((NBTTagList) tag).tagList) sb.append(canonical((NBTBase) o)).append(',');
			return sb.append(']').toString();
		}
		if(tag instanceof NBTTagByteArray) {
			byte[] a = ((NBTTagByteArray) tag).func_150292_c();
			StringBuilder sb = new StringBuilder("B").append(a.length).append('[');
			for(byte b : a) sb.append(String.format("%02x", b));
			return sb.append(']').toString();
		}
		if(tag instanceof NBTTagIntArray) {
			int[] a = ((NBTTagIntArray) tag).func_150302_c();
			StringBuilder sb = new StringBuilder("I").append(a.length).append('[');
			for(int i : a) sb.append(Integer.toHexString(i)).append(',');
			return sb.append(']').toString();
		}
		if(tag instanceof NBTTagString) {
			String str = ((NBTTagString) tag).func_150285_a_();
			return "S" + str.length() + ":" + str;
		}
		return tag.getId() + ":" + tag.toString();
	}

	// block layout, 1024 bytes
	public static final int MANIFEST = 124;
	public static final int MOD_PART = 128;
	public static final int ITEM_PART = 192;
	public static final int TYPE_PART = 320;
	public static final int NOISE = 256;
	public static final int BLOCK_BYTES = 4 + MANIFEST + MOD_PART + ITEM_PART + TYPE_PART + NOISE;

	/**
	 * Block number n of a type in a bridge. Needs the key: call {@link #loadKey} on the server thread first.
	 * <pre>
	 * offset size
	 *    0     4  "NTB2"
	 *    4   124  manifest, text: "type=&lt;type id&gt;;block=&lt;n&gt;;items=&lt;first&gt;-&lt;last&gt;;" padded with '.'
	 *  128   128  mod part:  the same for every type of the mod ("hbm", "minecraft", ...)
	 *  256   192  item part: the same for every metadata and NBT variant of the item ("hbm:ingot_steel")
	 *  448   320  type part: the same for every block of the type, in every bridge
	 *  768   256  noise: unique to this bridge, type and block
	 * </pre>
	 * The type id is "&lt;mod&gt;:&lt;item&gt;@&lt;meta&gt;[#&lt;nbt hash&gt;]". All parts but the manifest are random bytes from the key.
	 */
	public static byte[] block(String bridgeId, String typeId, int n) {
		byte[] key = cachedKey;
		if(key == null) throw new IllegalStateException("world key not loaded");
		int at = typeId.indexOf('@');
		String item = at >= 0 ? typeId.substring(0, at) : typeId;
		int colon = item.indexOf(':');
		String mod = colon >= 0 ? item.substring(0, colon) : "?";

		byte[] out = new byte[BLOCK_BYTES];
		int pos = put(out, 0, "NTB2".getBytes(StandardCharsets.US_ASCII));
		pos = put(out, pos, manifest(typeId, n));
		pos = put(out, pos, stream(key, "mod|" + mod, MOD_PART));
		pos = put(out, pos, stream(key, "item|" + item, ITEM_PART));
		pos = put(out, pos, stream(key, "type|" + typeId, TYPE_PART));
		put(out, pos, stream(key, "noise|" + bridgeId + "|" + typeId + "|" + n, NOISE));
		return out;
	}

	private static byte[] manifest(String typeId, int n) {
		long first = (long) n * BridgeStorage.itemsPerBlock();
		String text = "type=" + typeId + ";block=" + n + ";items=" + first + "-" + (first + BridgeStorage.itemsPerBlock() - 1) + ";";
		byte[] out = new byte[MANIFEST];
		java.util.Arrays.fill(out, (byte) '.');
		byte[] b = text.getBytes(StandardCharsets.UTF_8);
		System.arraycopy(b, 0, out, 0, Math.min(b.length, MANIFEST));
		return out;
	}

	private static int put(byte[] out, int pos, byte[] part) {
		System.arraycopy(part, 0, out, pos, part.length);
		return pos + part.length;
	}

	public static boolean isKeyLoaded() {
		return cachedKey != null;
	}

	/** Deterministic pseudo random bytes: sha256(key | id | counter) blocks */
	private static byte[] stream(byte[] key, String id, int length) {
		byte[] out = new byte[length];
		byte[] idBytes = id.getBytes(StandardCharsets.UTF_8);
		int pos = 0;
		int counter = 0;
		try {
			MessageDigest md = MessageDigest.getInstance("SHA-256");
			while(pos < length) {
				md.reset();
				md.update(key);
				md.update(idBytes);
				md.update(new byte[] {(byte) (counter >> 24), (byte) (counter >> 16), (byte) (counter >> 8), (byte) counter});
				byte[] block = md.digest();
				int n = Math.min(block.length, length - pos);
				System.arraycopy(block, 0, out, pos, n);
				pos += n;
				counter++;
			}
		} catch(Exception ex) {
			throw new RuntimeException(ex);
		}
		return out;
	}

	public static byte[] sha256(byte[] data) {
		try {
			return MessageDigest.getInstance("SHA-256").digest(data);
		} catch(Exception ex) {
			throw new RuntimeException(ex);
		}
	}

	/** The secret world key, created on first use and kept in the overworld's saved data. Server thread only. */
	public static synchronized void loadKey() {
		MinecraftServer server = MinecraftServer.getServer();
		if(server == null || server.worldServerForDimension(0) == null) return;
		World overworld = server.worldServerForDimension(0);
		if(cachedKey != null && cachedKeyWorld.get() == overworld) return;
		WorldKey data = (WorldKey) overworld.mapStorage.loadData(WorldKey.class, WorldKey.NAME);
		if(data == null || data.key == null || data.key.length == 0) {
			data = new WorldKey(WorldKey.NAME);
			byte[] key = new byte[32];
			new SecureRandom().nextBytes(key);
			data.key = key;
			data.markDirty();
			overworld.mapStorage.setData(WorldKey.NAME, data);
		}
		cachedKey = data.key;
		cachedKeyWorld = new WeakReference<>(overworld);
	}

	/** On server stop, the next world has its own key */
	public static synchronized void unloadKey() {
		cachedKey = null;
		cachedKeyWorld.clear();
	}

	public static class WorldKey extends WorldSavedData {

		/** Same name as before the bridge rework: worlds keep their key */
		public static final String NAME = "ntmMatterPatternKey";
		public byte[] key;

		public WorldKey(String name) {
			super(name);
		}

		@Override
		public void readFromNBT(NBTTagCompound nbt) {
			this.key = nbt.getByteArray("key");
		}

		@Override
		public void writeToNBT(NBTTagCompound nbt) {
			nbt.setByteArray("key", key);
		}
	}
}
