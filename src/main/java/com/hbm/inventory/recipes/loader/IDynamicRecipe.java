package com.hbm.inventory.recipes.loader;

import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;

import net.minecraft.item.ItemStack;

/**
 * A recipe whose outputs depend on the items it is given (one recipe for every layer and quality of a lithography
 * wafer instead of one recipe each). The recipe's own outputItem is only shown in NEI and the recipe selector;
 * machine modules ask this method for the real outputs.
 */
public interface IDynamicRecipe {

	/** The outputs for these inputs (same order as the recipe's input slots, entries may be null), null if they do not make anything */
	public IOutput[] getOutputs(ItemStack[] inputs);
}
