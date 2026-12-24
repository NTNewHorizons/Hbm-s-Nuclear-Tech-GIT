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
	 * Tier of the OC parts whose quality does something, and of the chips they are made from, by their OC item name
	 * (li.cil.oc.api.Items). Everything else (cases, screens, cards, upgrades, ...) is neutral: it carries no quality,
	 * and it takes no damaged parts, because the disassembler would give them back as good ones.
	 * RAM goes 1, 2, 2, 2, 3, 3 (ram2-4 are tier 1.5-2.5).
	 */
	private static final Map<String, Integer> TIERS = new HashMap<>();

	static {
		for(int i = 1; i <= 3; i++) for(String part : new String[] {"chip", "cpu", "graphicsCard", "hdd"}) TIERS.put(part + i, i);
		for(int i = 1; i <= 6; i++) TIERS.put("ram" + i, i == 1 ? 1 : i <= 4 ? 2 : 3);
		for(String part : new String[] {"apu1", "apu2", "apuCreative"}) TIERS.put(part, 3);
	}

	/** Tier of an OC part that carries a quality, -1 if it is neutral or no OC part */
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

	/** An OC part made from damaged chips */
	public static boolean isDamagedPart(ItemStack stack) {
		return ElectronicsConfig.ocChipQuality && stack != null && stack.hasTagCompound() && ChipQuality.of(stack) == ChipQuality.DAMAGED && isOC(stack);
	}

	/**
	 * Quality of what is made from the ingredients, NONE if it is neutral. Null if it does not take damaged ones: they
	 * only fit tier 1-2 parts that carry a quality. Cursed (digamma) chips fit any OC part.
	 */
	public static ChipQuality forOutput(ItemStack output, ItemStack... ingredients) {
		if(!ElectronicsConfig.ocChipQuality) return ChipQuality.NONE;
		int tier = tier(output);
		if(tier < 0) {
			for(ItemStack stack : ingredients) if(isDamagedPart(stack)) return null;
			return ChipQuality.NONE;
		}
		ChipQuality q = worst(ingredients);
		return q == ChipQuality.DAMAGED && tier >= 3 ? null : q;
	}

	/** Whether an ingredient can stand in for another one without changing what a recipe makes: OC parts need the same quality and overclock */
	public static boolean sameQuality(ItemStack wanted, ItemStack found) {
		if(!ElectronicsConfig.ocChipQuality || !isOC(found)) return true;
		return ChipQuality.of(wanted) == ChipQuality.of(found) && ChipQuality.isOverclocked(wanted) == ChipQuality.isOverclocked(found);
	}

	private static final RecipeOverclock OVERCLOCK = new RecipeOverclock();

	/**
	 * The one quality rule for everything crafted from a grid (crafting table, AE2 patterns): the result gets the
	 * quality of its worst ingredient, whatever tag the recipe itself put on it; null if a damaged ingredient would go
	 * into a part that does not accept it. The overclock recipe is the one exception, its result keeps its tags.
	 * Returns the result itself when nothing changes.
	 */
	public static ItemStack adjustCraftingResult(ItemStack result, net.minecraft.inventory.InventoryCrafting inv) {
		if(!ElectronicsConfig.ocChipQuality || result == null || inv == null || !Loader.isModLoaded("OpenComputers")) return result;
		ItemStack[] ingredients = new ItemStack[inv.getSizeInventory()];
		for(int i = 0; i < ingredients.length; i++) ingredients[i] = inv.getStackInSlot(i);
		ChipQuality q = forOutput(result, ingredients);
		if(q == null) return null;
		if(tier(result) < 0 || OVERCLOCK.getCraftingResult(inv) != null) return result;
		ItemStack adjusted = ChipQuality.apply(result.copy(), q);
		return ItemStack.areItemStackTagsEqual(adjusted, result) ? result : adjusted;
	}

	/**
	 * Disassembling returns the parts of the recipe, which have no quality: they get the one of the disassembled part.
	 * Tier 1 parts are neutral, they only get it from a tier 1 part and never a better one.
	 */
	public static void adjustDisassembled(ItemStack part, ItemStack[] ingredients) {
		if(!ElectronicsConfig.ocChipQuality || ingredients == null) return;
		int partTier = tier(part);
		if(partTier < 0) return;
		ChipQuality q = ChipQuality.of(part);
		for(ItemStack stack : ingredients) {
			int tier = tier(stack);
			if(tier >= 2 || tier == 1 && partTier == 1 && q != ChipQuality.PERFECT) ChipQuality.apply(stack, q);
		}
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
