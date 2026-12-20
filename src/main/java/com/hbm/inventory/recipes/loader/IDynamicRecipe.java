package com.hbm.inventory.recipes.loader;

import java.util.List;

import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;

import net.minecraft.item.ItemStack;

/**
 * A recipe whose outputs depend on the items it is given (one recipe for every layer and quality of a lithography
 * wafer instead of one recipe each). The recipe's own outputItem is only shown in the recipe selector; machine
 * modules ask {@link #getOutputs} for the real outputs and NEI shows {@link #getNEIVariants}.
 */
public interface IDynamicRecipe {

	/** The outputs for these inputs (same order as the recipe's input slots, entries may be null), null if they do not make anything */
	public IOutput[] getOutputs(ItemStack[] inputs);

	/** Every input the recipe takes with the outputs it makes, for NEI: the inputs and outputs of one variant belong together */
	public List<Variant> getNEIVariants();

	public static class Variant {
		/** One entry per item input slot */
		public final ItemStack[] inputs;
		/** One entry per item output, with NEI tooltips (chances) */
		public final ItemStack[] outputs;

		public Variant(ItemStack[] inputs, ItemStack[] outputs) {
			this.inputs = inputs;
			this.outputs = outputs;
		}
	}
}
