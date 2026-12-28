package com.hbm.module.machine;

import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.util.BobMathUtil;

import api.hbm.energymk2.IEnergyHandlerMK2;
import net.minecraft.item.ItemStack;

/**
 * Holds the selected exposure (coolant) recipe of the lithograph (selector GUI, NBT, sync, tank types) and the cycle
 * progress. The cycle itself is run by the tile entity, like the SILEX does, because of the beam, the quality roll and
 * the four output slots, so update() is never called.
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

	/** Types the coolant tanks by the selected recipe and makes them big enough for it (hbmLithograph.json may change the amounts) */
	@Override
	public void setupTanks(GenericRecipe recipe) {
		super.setupTanks(recipe);
		if(recipe == null) return;
		for(int i = 0; i < inputTanks.length; i++) if(recipe.inputFluid != null && recipe.inputFluid.length > i) inputTanks[i].changeTankSize(BobMathUtil.max(inputTanks[i].getFill(), recipe.inputFluid[i].fill * 16, 16_000));
		for(int i = 0; i < outputTanks.length; i++) if(recipe.outputFluid != null && recipe.outputFluid.length > i) outputTanks[i].changeTankSize(BobMathUtil.max(outputTanks[i].getFill(), recipe.outputFluid[i].fill * 16, 16_000));
	}
}
