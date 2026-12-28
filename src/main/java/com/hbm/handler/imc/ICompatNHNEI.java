package com.hbm.handler.imc;

import net.minecraft.item.ItemStack;

public interface ICompatNHNEI {
	/**
	 * First item on the list is the icon for the recipe in the NEI GUI, the
	 * rest are displayed on the sidebar as other items that can be used for the
	 * same purpose
	 **/
	public ItemStack[] getMachinesForRecipe();
	public String getRecipeID();
	/** Height of one recipe, taller ones than the default get a page each */
	public default int getRecipeHeight() { return 65; }

	default int getHandlerHeight() { return getRecipeHeight(); }
	default int getHandlerWidth() { return 166; }
	default int getMaxRecipesPerPage() { return getHandlerHeight() > 65 ? 1 : 3; }
	default boolean allowOverflowY() { return false; }
}
