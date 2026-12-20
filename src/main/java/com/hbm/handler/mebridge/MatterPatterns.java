package com.hbm.handler.mebridge;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.common.registry.GameRegistry.UniqueIdentifier;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.CraftingManager;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;
import net.minecraft.world.WorldSavedData;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

/**
 * Matter patterns: the bytes the ME Data Bridge stores per item type.
 *
 * <pre>
 * pattern  = "NTP1" varint(headerLength) header u8(childCount) child*
 * child    = u8(0) varint(length) pattern        (embedded ingredient, plain, byte-identical everywhere)
 *          | u8(1) 32 bytes sha256(pattern)       (reference, used past the nesting limit or the size cap)
 * </pre>
 * Raw materials (no crafting recipe) have random headers generated from a secret world key, so patterns can be
 * stored but never forged. Crafted items embed the patterns of their ingredients in plain form, so a smart archiver
 * can deduplicate them; a naive one stores every copy.
 */
public class MatterPatterns {

	public static final int MAX_DEPTH = 6;
	/** Patterns never get bigger than this, so any of them fits the smallest bridge cache (64 KB) */
	public static final int SIZE_CAP = 24 * 1024;

	private static final Map<String, byte[]> cache = new LinkedHashMap<String, byte[]>(256, 0.75F, true) {
		@Override protected boolean removeEldestEntry(Map.Entry<String, byte[]> eldest) { return size() > 4096; }
	};
	private static Map<Item, List<IRecipe>> recipeIndex;
	private static byte[] cachedKey;
	private static World cachedKeyWorld;

	/** Stable id of an item type: registry name, meta and a hash of the NBT */
	public static String typeId(ItemStack stack) {
		UniqueIdentifier uid = GameRegistry.findUniqueIdentifierFor(stack.getItem());
		String name = uid != null ? uid.modId + ":" + uid.name : String.valueOf(Item.getIdFromItem(stack.getItem()));
		String id = name + "@" + stack.getItemDamage();
		if(stack.hasTagCompound() && !stack.stackTagCompound.hasNoTags()) {
			byte[] hash = sha256(canonical(stack.stackTagCompound).getBytes(StandardCharsets.UTF_8));
			StringBuilder hex = new StringBuilder("#");
			for(int i = 0; i < 8; i++) hex.append(String.format("%02x", hash[i]));
			id += hex;
		}
		return id;
	}

	/** NBT as text with sorted keys, so equal tags always give the same id regardless of insertion order */
	public static String canonical(net.minecraft.nbt.NBTBase tag) {
		if(tag instanceof NBTTagCompound) {
			NBTTagCompound c = (NBTTagCompound) tag;
			java.util.List<String> keys = new ArrayList<>();
			for(Object k : c.func_150296_c()) keys.add((String) k);
			java.util.Collections.sort(keys);
			StringBuilder sb = new StringBuilder("{");
			for(String k : keys) sb.append(k).append(':').append(canonical(c.getTag(k))).append(',');
			return sb.append('}').toString();
		}
		if(tag instanceof net.minecraft.nbt.NBTTagList) {
			net.minecraft.nbt.NBTTagList l = (net.minecraft.nbt.NBTTagList) tag;
			net.minecraft.nbt.NBTTagList copy = (net.minecraft.nbt.NBTTagList) l.copy();
			StringBuilder sb = new StringBuilder("[");
			while(copy.tagCount() > 0) sb.append(canonical(copy.removeTag(0))).append(',');
			return sb.append(']').toString();
		}
		return tag.getId() + ":" + tag.toString();
	}

	public static synchronized byte[] get(World world, ItemStack stack) {
		key(world); // first: a different save clears the cache before it can answer with the old key's bytes
		String id = typeId(stack);
		byte[] cached = cache.get(id);
		if(cached != null) return cached;
		byte[] pattern = build(world, stack, 0, new HashSet<String>());
		cache.put(id, pattern);
		return pattern;
	}

	public static boolean matches(World world, ItemStack stack, byte[] data) {
		return data != null && java.util.Arrays.equals(get(world, stack), data);
	}

	private static byte[] build(World world, ItemStack stack, int depth, Set<String> path) {
		String id = typeId(stack);
		List<ItemStack> ingredients = !path.contains(id) ? findIngredients(stack) : null;
		boolean raw = ingredients == null || ingredients.isEmpty();

		int seed = id.hashCode();
		int headerLength = raw ? 2048 + Math.floorMod(seed, 2048) : 1024 + Math.floorMod(seed, 1024);
		byte[] header = stream(key(world), id, headerLength);

		ByteArrayOutputStream out = new ByteArrayOutputStream();
		out.write('N'); out.write('T'); out.write('P'); out.write('1');
		writeVarInt(out, headerLength);
		out.write(header, 0, header.length);

		if(raw) {
			out.write(0);
			return out.toByteArray();
		}

		if(depth >= MAX_DEPTH) {
			// past the nesting limit the ingredients are only referenced, by the hash of their own header
			out.write(ingredients.size());
			for(ItemStack ing : ingredients) {
				out.write(1);
				byte[] hash = sha256(stream(key(world), typeId(ing), 64));
				out.write(hash, 0, hash.length);
			}
			return out.toByteArray();
		}

		path.add(id);
		List<byte[]> children = new ArrayList<>();
		for(ItemStack ing : ingredients) children.add(build(world, ing, depth + 1, path));
		path.remove(id);

		out.write(children.size());
		int size = out.size();
		for(byte[] child : children) {
			if(size + child.length + 5 <= SIZE_CAP - 33 * children.size()) {
				out.write(0);
				writeVarInt(out, child.length);
				out.write(child, 0, child.length);
				size += child.length + 5;
			} else {
				out.write(1);
				byte[] hash = sha256(child);
				out.write(hash, 0, hash.length);
				size += 33;
			}
		}
		return out.toByteArray();
	}

	/** Distinct ingredients of the first crafting table recipe that makes this item, null if there is none */
	private static List<ItemStack> findIngredients(ItemStack stack) {
		buildIndex();
		List<IRecipe> recipes = recipeIndex.get(stack.getItem());
		if(recipes == null) return null;
		for(IRecipe recipe : recipes) {
			ItemStack out = recipe.getRecipeOutput();
			if(out == null || out.getItemDamage() != stack.getItemDamage() && out.getItemDamage() != Short.MAX_VALUE) continue;
			List<ItemStack> list = new ArrayList<>();
			Set<String> seen = new HashSet<>();
			for(Object o : inputs(recipe)) {
				ItemStack ing = resolve(o);
				if(ing == null || ing.getItem() == null) continue;
				ing = ing.copy();
				ing.stackSize = 1;
				if(ing.getItemDamage() == Short.MAX_VALUE) ing.setItemDamage(0);
				if(seen.add(typeId(ing))) list.add(ing);
			}
			if(!list.isEmpty()) return list;
		}
		return null;
	}

	private static Object[] inputs(IRecipe recipe) {
		if(recipe instanceof ShapedRecipes) return ((ShapedRecipes) recipe).recipeItems;
		if(recipe instanceof ShapelessRecipes) return ((ShapelessRecipes) recipe).recipeItems.toArray();
		if(recipe instanceof ShapedOreRecipe) return ((ShapedOreRecipe) recipe).getInput();
		if(recipe instanceof ShapelessOreRecipe) return ((ShapelessOreRecipe) recipe).getInput().toArray();
		return new Object[0];
	}

	private static ItemStack resolve(Object o) {
		if(o instanceof ItemStack) return (ItemStack) o;
		if(o instanceof List && !((List) o).isEmpty() && ((List) o).get(0) instanceof ItemStack) return (ItemStack) ((List) o).get(0);
		return null;
	}

	private static synchronized void buildIndex() {
		if(recipeIndex != null) return;
		recipeIndex = new HashMap<>();
		for(Object o : CraftingManager.getInstance().getRecipeList()) {
			if(!(o instanceof IRecipe)) continue;
			IRecipe recipe = (IRecipe) o;
			ItemStack out = recipe.getRecipeOutput();
			if(out == null || out.getItem() == null) continue;
			recipeIndex.computeIfAbsent(out.getItem(), k -> new ArrayList<>()).add(recipe);
		}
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

	private static void writeVarInt(ByteArrayOutputStream out, int value) {
		while((value & ~0x7F) != 0) {
			out.write((value & 0x7F) | 0x80);
			value >>>= 7;
		}
		out.write(value);
	}

	/** The secret world key, created on first use and kept in the overworld's saved data */
	private static synchronized byte[] key(World world) {
		net.minecraft.server.MinecraftServer server = net.minecraft.server.MinecraftServer.getServer();
		World overworld = server != null && server.worldServerForDimension(0) != null ? server.worldServerForDimension(0) : world;
		if(cachedKey != null && cachedKeyWorld == overworld) return cachedKey;
		WorldKey data = (WorldKey) overworld.mapStorage.loadData(WorldKey.class, WorldKey.NAME);
		if(data == null || data.key == null || data.key.length == 0) {
			data = new WorldKey(WorldKey.NAME);
			byte[] key = new byte[32];
			new SecureRandom().nextBytes(key);
			data.key = key;
			data.markDirty();
			overworld.mapStorage.setData(WorldKey.NAME, data);
		}
		cache.clear(); // a different save: patterns of the old key are worthless
		cachedKey = data.key;
		cachedKeyWorld = overworld;
		return cachedKey;
	}

	public static class WorldKey extends WorldSavedData {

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
