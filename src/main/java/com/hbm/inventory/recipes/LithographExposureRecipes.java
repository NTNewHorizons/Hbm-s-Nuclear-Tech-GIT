package com.hbm.inventory.recipes;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.hbm.config.ElectronicsConfig;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.LithographyRecipes.Coolant;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.tileentity.machine.TileEntityMachineLithograph.Exposure;
import com.hbm.util.ChipQuality;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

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
	@Override public GenericRecipe instantiateRecipe(String name) { return new ExposureRecipe(name); }

	public static String name(Coolant coolant) {
		return PREFIX + coolant.name().toLowerCase(Locale.US);
	}

	/** The coolant of an exposure recipe (its fluid input), null if none */
	public static Coolant coolantOf(GenericRecipe recipe) {
		if(!ElectronicsConfig.photolithography) return null;
		if(recipe == null || recipe.inputFluid == null || recipe.inputFluid.length == 0) return null;
		return Coolant.fromFluid(recipe.inputFluid[0].type);
	}

	/** All recipes with a coolant the lithograph knows */
	public static List<GenericRecipe> getExposures() {
		List<GenericRecipe> list = new ArrayList<>();
		for(GenericRecipe recipe : INSTANCE.recipeOrderedList) if(coolantOf(recipe) != null) list.add(recipe);
		return list;
	}

	/** Their coolants as fluid icons, for NEI */
	public static ItemStack[] getCoolants() {
		return getExposures().stream().map(recipe -> ItemFluidIcon.make(recipe.inputFluid[0])).toArray(ItemStack[]::new);
	}

	@Override
	public boolean allowEmptyRecipeList() { return !ElectronicsConfig.photolithography; }

	@Override
	public void registerDefaults() {
		if(!ElectronicsConfig.photolithography) return;
		CrystalKind logic = CrystalKind.LOGIC;
		for(Coolant coolant : Coolant.values()) {
			GenericRecipe recipe = new ExposureRecipe(name(coolant)).setupNamed((int) Math.max(1, Math.round(logic.duration * coolant.timeMult)), logic.power)
					.setIcon(ItemFluidIcon.make(coolant.getInput(), LithographyRecipes.COOLANT_PER_EXPOSURE))
					.inputFluids(new FluidStack(coolant.getInput(), LithographyRecipes.COOLANT_PER_EXPOSURE));
			if(coolant.getOutput() != null) recipe.outputFluids(new FluidStack(coolant.getOutput(), LithographyRecipes.COOLANT_PER_EXPOSURE));
			this.register(recipe);
		}
	}

	/** Chance of a quality as text, e.g. "8%" */
	public static String chance(Exposure exposure, ChipQuality quality) {
		double chance = exposure.getChance(quality);
		return String.format(Locale.US, chance == Math.rint(chance) ? "%.0f%%" : "%.1f%%", chance);
	}

	/** Also lists the chances of every crystal kind, without upgrades and process maturity */
	public static class ExposureRecipe extends GenericRecipe {

		public ExposureRecipe(String name) { super(name); }

		@Override
		public List<String> print() {
			List<String> list = super.print();
			if(coolantOf(this) == null) return list;
			list.add(EnumChatFormatting.BOLD + I18nUtil.resolveKey("lithography.gui.baseChances") + ":");
			list.add("  " + join(ChipQuality.PERFECT, ChipQuality.IMPRECISE, ChipQuality.DAMAGED));
			for(CrystalKind kind : CrystalKind.values()) {
				if(LithographyRecipes.isHiddenFromNEI(kind)) continue;
				Exposure exposure = new Exposure(this, kind, 0, 0);
				ChipQuality[] qualities = LithographyRecipes.finalQualities(kind);
				String[] chances = new String[qualities.length];
				for(int i = 0; i < qualities.length; i++) {
					chances[i] = qualities[i].color + chance(exposure, qualities[i]);
					if(qualities[i] == ChipQuality.CURSED) chances[i] += " " + I18nUtil.resolveKey(qualities[i].getUnlocalized());
				}
				list.add("  " + EnumChatFormatting.GRAY + I18nUtil.resolveKey(kind.getUnlocalized()) + ": " + String.join(EnumChatFormatting.GRAY + " / ", chances));
			}
			return list;
		}

		private static String join(ChipQuality... qualities) {
			String[] names = new String[qualities.length];
			for(int i = 0; i < names.length; i++) names[i] = qualities[i].color + I18nUtil.resolveKey(qualities[i].getUnlocalized());
			return String.join(EnumChatFormatting.GRAY + " / ", names);
		}
	}
}
