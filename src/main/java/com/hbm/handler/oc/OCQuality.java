package com.hbm.handler.oc;

import com.hbm.util.ChipQuality;

import cpw.mods.fml.common.Loader;
import cpw.mods.fml.common.registry.GameRegistry;
import cpw.mods.fml.common.registry.GameRegistry.UniqueIdentifier;
import net.minecraft.item.ItemStack;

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
	 * OC parts of tier 2 and up are built from lithography chips, so an untagged one is imprecise, not neutral.
	 * Tier 1 parts (press chips, transistors, ...) are neutral and do not limit the quality of what they go into.
	 */
	public static boolean carriesQuality(ItemStack stack) {
		if(!isOC(stack)) return false;
		String name = name(stack);
		if(name == null) return false;
		if(name.startsWith("ram")) return !name.equals("ram1");
		if(name.startsWith("apu") || name.startsWith("server")) return true;
		return name.endsWith("2") || name.endsWith("3");
	}

	/** Quality the soldered output should get, NONE if the output is not an OC part. */
	public static ChipQuality forOutput(ItemStack output, ItemStack... ingredients) {
		if(!isOC(output)) return ChipQuality.NONE;
		return worst(ingredients);
	}

	/** Damaged chips only fit tier 1-2 parts, cursed (digamma) chips fit any OC part. */
	public static boolean allows(ItemStack output, ChipQuality quality) {
		if(quality != ChipQuality.DAMAGED || !isOC(output)) return true;
		String name = name(output);
		if(name == null) return true;
		if(name.startsWith("apu") || name.startsWith("server") || name.startsWith("terminalServer")) return false;
		// ram1-6 are tiers 1, 1.5, 2, 2.5, 3, 3.5 (OC divides the sub-tier by two): only ram5/ram6 are tier 3
		if(name.startsWith("ram")) return !(name.equals("ram5") || name.equals("ram6"));
		return !name.endsWith("3");
	}

	/**
	 * Crafting table: returns the result with the worst ingredient quality applied, null if a damaged ingredient would
	 * go into a part that does not accept it, or the result itself when nothing applies.
	 */
	public static ItemStack adjustCraftingResult(ItemStack result, net.minecraft.inventory.InventoryCrafting inv) {
		if(result == null || inv == null || !isOC(result)) return result;
		if(result.hasTagCompound() && result.stackTagCompound.hasKey(ChipQuality.NBT_KEY)) return result; // e.g. overclock recipe
		ItemStack[] ingredients = new ItemStack[inv.getSizeInventory()];
		for(int i = 0; i < ingredients.length; i++) ingredients[i] = inv.getStackInSlot(i);
		ChipQuality q = worst(ingredients);
		if(q == ChipQuality.NONE || q == ChipQuality.IMPRECISE) return result;
		if(!allows(result, q)) return null;
		return ChipQuality.apply(result.copy(), q);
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
		if(stack == null || !stack.hasTagCompound() || !stack.stackTagCompound.hasKey(ChipQuality.NBT_KEY)) return 1D;
		ChipQuality q = ChipQuality.byOrdinal(stack.stackTagCompound.getInteger(ChipQuality.NBT_KEY));
		switch(q) {
		case PERFECT: return ChipQuality.PERFECT.performance + (ChipQuality.isOverclocked(stack) ? OVERCLOCK_BONUS : 0D);
		case DAMAGED: return ChipQuality.DAMAGED.performance;
		case CURSED: return ChipQuality.CURSED.performance;
		default: return 1D;
		}
	}

	/** Extra performance of an overclocked part */
	public static final double OVERCLOCK_BONUS = 0.25D;
	/** Extra computer energy use per overclocked part (fraction of the base cost) */
	public static final double OVERCLOCK_POWER = 0.5D;

	/** Only perfect processors, APUs, graphics cards and memory can be overclocked, and only once. */
	public static boolean canOverclock(ItemStack stack) {
		if(!isOC(stack) || ChipQuality.of(stack) != ChipQuality.PERFECT || ChipQuality.isOverclocked(stack)) return false;
		String name = name(stack);
		return name != null && (name.startsWith("cpu") || name.startsWith("apu") || name.startsWith("graphicsCard") || name.startsWith("ram"));
	}

	public static boolean isCursed(ItemStack stack) {
		return stack != null && stack.hasTagCompound() && stack.stackTagCompound.getInteger(ChipQuality.NBT_KEY) == ChipQuality.CURSED.ordinal() && stack.stackTagCompound.hasKey(ChipQuality.NBT_KEY);
	}
}
