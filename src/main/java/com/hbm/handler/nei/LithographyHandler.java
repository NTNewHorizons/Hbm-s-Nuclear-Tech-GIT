package com.hbm.handler.nei;

import java.awt.Rectangle;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.gui.GUIMachineLithograph;
import com.hbm.inventory.recipes.LithographyRecipes;

public class LithographyHandler extends NEIUniversalHandler {

	public LithographyHandler() {
		super("tile.machine_lithograph.name", ModBlocks.machine_lithograph, LithographyRecipes.getExposureRecipes());
	}

	/** Clicking the progress bar in the lithograph shows its exposure steps */
	@Override
	public void loadTransferRects() {
		super.loadTransferRects();
		transferRectsGui.add(new RecipeTransferRect(new Rectangle(62, 126, 70, 16), getKey()));
		guiGui.add(GUIMachineLithograph.class);
		RecipeTransferRectHandler.registerRectsToGuis(guiGui, transferRectsGui);
	}

	@Override
	public String getKey() {
		return "ntmLithography";
	}
}
