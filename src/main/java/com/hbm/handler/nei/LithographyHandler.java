package com.hbm.handler.nei;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.recipes.LithographyRecipes;

public class LithographyHandler extends NEIUniversalHandler {

	public LithographyHandler() {
		super("tile.machine_lithograph.name", ModBlocks.machine_lithograph, LithographyRecipes.getExposureRecipes());
	}

	@Override
	public String getKey() {
		return "ntmLithography";
	}
}
