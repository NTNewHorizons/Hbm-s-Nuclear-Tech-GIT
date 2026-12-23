package com.hbm.handler.oc;

import java.util.IdentityHashMap;
import java.util.Map;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.world.World;

/**
 * A recipe of an OC part whose result follows the chip quality rule. For AE2, which asks recipes for their result
 * instead of the CraftingManager.
 */
public class QualityRecipe implements IRecipe {

	/** One wrapper per recipe: AE2 compares recipes by identity */
	private static final Map<IRecipe, IRecipe> WRAPPERS = new IdentityHashMap<>();

	private final IRecipe recipe;

	private QualityRecipe(IRecipe recipe) {
		this.recipe = recipe;
	}

	/** The recipe itself if it has nothing to do with OC parts */
	public static synchronized IRecipe wrap(IRecipe recipe, InventoryCrafting inv) {
		if(recipe == null || recipe instanceof QualityRecipe) return recipe;
		boolean relevant = OCQuality.isOC(recipe.getRecipeOutput());
		for(int i = 0; !relevant && i < inv.getSizeInventory(); i++) relevant = OCQuality.isDamagedPart(inv.getStackInSlot(i));
		if(!relevant) return recipe;
		return WRAPPERS.computeIfAbsent(recipe, QualityRecipe::new);
	}

	@Override public boolean matches(InventoryCrafting inv, World world) { return recipe.matches(inv, world); }
	@Override public ItemStack getCraftingResult(InventoryCrafting inv) { return OCQuality.adjustCraftingResult(recipe.getCraftingResult(inv), inv); }
	@Override public int getRecipeSize() { return recipe.getRecipeSize(); }
	@Override public ItemStack getRecipeOutput() { return recipe.getRecipeOutput(); }
}
