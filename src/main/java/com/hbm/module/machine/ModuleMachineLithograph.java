package com.hbm.module.machine;

import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;

import api.hbm.energymk2.IEnergyHandlerMK2;
import net.minecraft.item.ItemStack;

/**
 * Holds the selected exposure (coolant) recipe of the lithograph (selector GUI, NBT, sync, tank types). The processing
 * itself is done by the tile entity because of the beam, coolant and quality logic, so update() is never called.
 */
public class ModuleMachineLithograph extends ModuleMachineBase {

	public ModuleMachineLithograph(int index, IEnergyHandlerMK2 battery, ItemStack[] slots, int in, int out, FluidTank coolantIn, FluidTank coolantOut) {
		super(index, battery, slots);
		this.inputSlots = new int[] {in};
		this.outputSlots = new int[] {out};
		this.inputTanks = new FluidTank[] {coolantIn};
		this.outputTanks = new FluidTank[] {coolantOut};
	}

	@Override
	public GenericRecipes getRecipeSet() {
		return LithographExposureRecipes.INSTANCE;
	}

	// setupTanks: the base implementation types the coolant tanks by the selected coolant recipe
}
