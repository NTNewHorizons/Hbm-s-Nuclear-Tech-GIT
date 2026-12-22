package com.hbm.inventory.recipes;

import java.util.Locale;

import com.hbm.config.ElectronicsConfig;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.LithographyRecipes.Coolant;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutput;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutputMulti;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.util.ChipQuality;

import net.minecraft.item.ItemStack;

/**
 * Exposure recipes of the lithograph: one per coolant, like the supercomputer. Every crystal kind runs on each of
 * them, the wafer decides the kind. The recipe's duration and power are the values for a logic crystal and can be
 * changed in hbmLithograph.json; the tile entity scales them by the kind. Faster coolants trade time for defects
 * (see LithographyRecipes.Coolant).
 */
public class LithographExposureRecipes extends GenericRecipes<GenericRecipe> {

	public static final LithographExposureRecipes INSTANCE = new LithographExposureRecipes();
	public static final String PREFIX = "litho.";

	@Override public int inputItemLimit() { return 1; }
	@Override public int inputFluidLimit() { return 1; }
	@Override public int outputItemLimit() { return 1; }
	@Override public int outputFluidLimit() { return 1; }

	@Override public String getFileName() { return "hbmLithograph.json"; }
	@Override public GenericRecipe instantiateRecipe(String name) { return new GenericRecipe(name); }

	public static String name(Coolant coolant) {
		return PREFIX + coolant.name().toLowerCase(Locale.US);
	}

	/** The coolant of an exposure recipe (its fluid input), null if none */
	public static Coolant coolantOf(GenericRecipe recipe) {
		if(!ElectronicsConfig.photolithography) return null;
		if(recipe == null || recipe.inputFluid == null || recipe.inputFluid.length == 0) return null;
		return Coolant.fromFluid(recipe.inputFluid[0].type);
	}

	@Override
	public boolean allowEmptyRecipeList() { return !ElectronicsConfig.photolithography; }

	@Override
	public void registerDefaults() {
		if(!ElectronicsConfig.photolithography) return;
		CrystalKind logic = CrystalKind.LOGIC;
		for(Coolant coolant : Coolant.values()) {
			GenericRecipe recipe = new GenericRecipe(name(coolant)).setupNamed((int) Math.max(1, Math.round(logic.duration * coolant.timeMult)), logic.power)
					.setIcon(ItemFluidIcon.make(coolant.getInput(), LithographyRecipes.COOLANT_PER_EXPOSURE))
					.inputFluids(new FluidStack(coolant.getInput(), LithographyRecipes.COOLANT_PER_EXPOSURE));
			if(coolant.getOutput() != null) recipe.outputFluids(new FluidStack(coolant.getOutput(), LithographyRecipes.COOLANT_PER_EXPOSURE));
			this.register(recipe);
		}
	}
}
