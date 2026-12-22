package com.hbm.handler.oc;

import com.hbm.config.ElectronicsConfig;
import com.hbm.util.ChipQuality;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.common.registry.GameRegistry.UniqueIdentifier;
import net.minecraft.item.ItemStack;

import java.util.HashMap;
import java.util.Map;

/**
 * Chip quality of OpenComputers parts. Parts soldered at the soldering station get the quality of the worst chip
 * they were made from, OC drivers read it back through the late mixins to scale call budget, RAM size and disk speed.
 * All OC API access is kept in this class so nothing touches OC classes when OC is absent.
 */
public class OCQuality {

	public static boolean isOC(ItemStack stack) {
		if(stack == null || stack.getItem() == null) return false;
		UniqueIdentifier id = GameRegistry.findUniqueIdentifierFor(stack.getItem());
		return id != null && "OpenComputers".equals(id.modId);
	}

	/** Worst quality of the given ingredient stacks, NONE if no ingredient carries a quality. */
	public static ChipQuality worst(ItemStack... ingredients) {
		ChipQuality worst = ChipQuality.NONE;
		for(ItemStack stack : ingredients) {
			ChipQuality q = ChipQuality.of(stack);
			if(q == ChipQuality.NONE && carriesQuality(stack)) q = ChipQuality.IMPRECISE; // imprecise parts carry no tag
			worst = ChipQuality.worst(worst, q);
		}
		return worst;
	}

	/**
	 * Tier of the OC parts that are made from chips, by their OC item name (li.cil.oc.api.Items). Parts that are not
	 * listed (new ones from an OC update, cables, tools, ...) are neutral: they carry no quality and accept anything.
	 * Servers and APUs count as tier 3, RAM goes 1, 2, 2, 2, 3, 3 (ram2-4 are tier 1.5-2.5).
	 */
	private static final Map<String, Integer> TIERS = new HashMap<>();

	static {
		for(int i = 1; i <= 3; i++) {
			for(String part : new String[] {"chip", "cpu", "graphicsCard", "hdd", "componentBus", "dataCard", "case", "screen"}) TIERS.put(part + i, i);
			TIERS.put("server" + i, 3);
		}
		for(int i = 1; i <= 2; i++) {
			for(String part : new String[] {"redstoneCard", "wlanCard", "microcontrollerCase", "droneCase", "tabletCase"}) TIERS.put(part + i, i);
		}
		for(int i = 1; i <= 6; i++) TIERS.put("ram" + i, i == 1 ? 1 : i <= 4 ? 2 : 3);
		for(String part : new String[] {"apu1", "apu2", "apuCreative", "serverCreative", "terminalServer"}) TIERS.put(part, 3);
	}

	/** Tier of an OC part made from chips, -1 if it is not one */
	public static int tier(ItemStack stack) {
		if(!isOC(stack)) return -1;
		String name = name(stack);
		Integer tier = name != null ? TIERS.get(name) : null;
		return tier != null ? tier : -1;
	}

	/**
	 * OC parts of tier 2 and up are built from lithography chips, so an untagged one is imprecise, not neutral.
	 * Tier 1 parts (press chips, transistors, ...) are neutral and do not limit the quality of what they go into.
	 */
	public static boolean carriesQuality(ItemStack stack) {
		return tier(stack) >= 2;
	}

	/** Quality the soldered output should get, NONE if the output is not an OC part. */
	public static ChipQuality forOutput(ItemStack output, ItemStack... ingredients) {
		if(!ElectronicsConfig.ocChipQuality || !isOC(output)) return ChipQuality.NONE;
		return worst(ingredients);
	}

	/** Damaged chips only fit tier 1-2 parts, cursed (digamma) chips fit any OC part. */
	public static boolean allows(ItemStack output, ChipQuality quality) {
		return quality != ChipQuality.DAMAGED || tier(output) < 3;
	}

	private static final RecipeOverclock OVERCLOCK = new RecipeOverclock();

	/**
	 * The one quality rule for everything crafted from a grid (crafting table, AE2 patterns): the result gets the
	 * quality of its worst ingredient, whatever tag the recipe itself put on it; null if a damaged ingredient would go
	 * into a part that does not accept it. The overclock recipe is the one exception, its result keeps its tags.
	 * Returns the result itself when nothing changes.
	 */
	public static ItemStack adjustCraftingResult(ItemStack result, net.minecraft.inventory.InventoryCrafting inv) {
		if(!ElectronicsConfig.ocChipQuality || result == null || inv == null || !isOC(result)) return result;
		if(OVERCLOCK.getCraftingResult(inv) != null) return result;
		ItemStack[] ingredients = new ItemStack[inv.getSizeInventory()];
		for(int i = 0; i < ingredients.length; i++) ingredients[i] = inv.getStackInSlot(i);
		ChipQuality q = worst(ingredients);
		if(!allows(result, q)) return null;
		ItemStack adjusted = ChipQuality.apply(result.copy(), q);
		return ItemStack.areItemStackTagsEqual(adjusted, result) ? result : adjusted;
	}

	public static String name(ItemStack stack) {
		if(!Loader.isModLoaded("OpenComputers")) return null;
		try {
			li.cil.oc.api.detail.ItemInfo info = li.cil.oc.api.Items.get(stack);
			return info == null ? null : info.name();
		} catch(Throwable t) {
			return null;
		}
	}

	/**
	 * Performance factor of an OC part. Perfect 125% (150% overclocked), imprecise (or no tag) 100%, damaged 60%,
	 * cursed 90% on average; a running machine with a cursed part makes its call budget fluctuate between 40% and 140%.
	 */
	public static double factor(ItemStack stack) {
		if(!ElectronicsConfig.ocChipQuality) return 1D;
		if(stack == null || !stack.hasTagCompound() || !stack.stackTagCompound.hasKey(ChipQuality.NBT_KEY)) return 1D;
		ChipQuality q = ChipQuality.byOrdinal(stack.stackTagCompound.getInteger(ChipQuality.NBT_KEY));
		switch(q) {
		case PERFECT: return ChipQuality.PERFECT.performance + (isOverclocked(stack) ? OVERCLOCK_BONUS : 0D);
		case DAMAGED: return ChipQuality.DAMAGED.performance;
		case CURSED: return ElectronicsConfig.cursedChips ? ChipQuality.CURSED.performance : 1D;
		default: return 1D;
		}
	}

	/** Extra performance of an overclocked part */
	public static final double OVERCLOCK_BONUS = 0.25D;
	/** Extra computer energy use per overclocked part (fraction of the base cost) */
	public static final double OVERCLOCK_POWER = 0.5D;

	/** Only perfect processors, APUs, graphics cards and memory can be overclocked, and only once. */
	public static boolean canOverclock(ItemStack stack) {
		if(!ElectronicsConfig.ocOverclocking) return false;
		if(!isOC(stack) || ChipQuality.of(stack) != ChipQuality.PERFECT || ChipQuality.isOverclocked(stack)) return false;
		String name = name(stack);
		return name != null && (name.startsWith("cpu") || name.startsWith("apu") || name.startsWith("graphicsCard") || name.startsWith("ram"));
	}

	/** Whether the part is overclocked and overclocking has an effect */
	public static boolean isOverclocked(ItemStack stack) {
		return ElectronicsConfig.ocOverclocking && ChipQuality.isOverclocked(stack);
	}

	public static boolean isCursed(ItemStack stack) {
		return ElectronicsConfig.ocChipQuality && ElectronicsConfig.cursedChips && stack != null && stack.hasTagCompound() && stack.stackTagCompound.getInteger(ChipQuality.NBT_KEY) == ChipQuality.CURSED.ordinal() && stack.stackTagCompound.hasKey(ChipQuality.NBT_KEY);
	}
}
