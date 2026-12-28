package com.hbm.items.machine.customfuel;

import java.util.HashMap;
import java.util.List;
import java.util.Map.Entry;

import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemRBMKRod;
import com.hbm.items.machine.customfuel.CustomFuelSpent.Reactor;
import com.hbm.tileentity.machine.TileEntityReactorZirnox;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.item.crafting.ShapedRecipes;
import net.minecraft.item.crafting.ShapelessRecipes;
import net.minecraftforge.oredict.ShapedOreRecipe;
import net.minecraftforge.oredict.ShapelessOreRecipe;

/**
 * Isotopes a vanilla fuel is made of, read from the crafting recipe of the fresh fuel that belongs to a spent vanilla item.
 * Shares are what matters, the vanilla items have the same isotope quanta as their custom counterparts anyway.
 */
public class VanillaFuelContent {

	private static final CustomFuelMix NONE = new CustomFuelMix();
	private static final HashMap<String, CustomFuelMix> cache = new HashMap();

	public static CustomFuelMix of(Reactor reactor, ItemStack spentVanilla) {
		if(spentVanilla == null || spentVanilla.getItem() == null) return null;
		String key = reactor + "|" + Item.getIdFromItem(spentVanilla.getItem()) + "|" + spentVanilla.getItemDamage();
		CustomFuelMix cached = cache.get(key);
		if(cached == null) {
			ItemStack freshVanilla = freshFor(reactor, spentVanilla);
			cached = freshVanilla != null ? fromRecipe(freshVanilla) : null;
			if(cached == null) cached = NONE;
			cache.put(key, cached);
		}
		return cached == NONE ? null : cached;
	}

	private static ItemStack freshFor(Reactor reactor, ItemStack spent) {
		switch(reactor) {
		case WATZ: return new ItemStack(ModItems.watz_pellet, 1, spent.getItemDamage());
		case PWR: return new ItemStack(ModItems.pwr_fuel, 1, spent.getItemDamage());
		case ZIRNOX:
			for(Entry<ComparableStack, ItemStack> entry : TileEntityReactorZirnox.fuelMap.entrySet()) {
				ItemStack depleted = entry.getValue();
				if(depleted.getItem() == spent.getItem() && depleted.getItemDamage() == spent.getItemDamage()) return entry.getKey().toStack();
			}
			return null;
		case RBMK:
			// pellets come from breaking rods, the rod is crafted from the billets
			for(Object o : Item.itemRegistry) {
				if(o instanceof ItemRBMKRod && ((ItemRBMKRod) o).pellet == spent.getItem()) return new ItemStack((Item) o);
			}
			return null;
		}
		return null;
	}

	private static CustomFuelMix fromRecipe(ItemStack out) {
		List recipes = net.minecraft.item.crafting.CraftingManager.getInstance().getRecipeList();
		for(Object o : recipes) {
			if(!(o instanceof IRecipe)) continue;
			IRecipe recipe = (IRecipe) o;
			ItemStack result = recipe.getRecipeOutput();
			if(result == null || result.getItem() != out.getItem() || result.getItemDamage() != out.getItemDamage()) continue;

			Object[] inputs = inputsOf(recipe);
			if(inputs == null) continue;

			CustomFuelMix sum = new CustomFuelMix();
			for(Object input : inputs) {
				ItemStack stack = input instanceof ItemStack ? (ItemStack) input : input instanceof List && !((List) input).isEmpty() ? (ItemStack) ((List) input).get(0) : null;
				if(stack == null || stack.getItem() == null) continue;
				ItemStack single = stack.copy();
				single.stackSize = 1;
				if(single.getItemDamage() == net.minecraftforge.oredict.OreDictionary.WILDCARD_VALUE) single.setItemDamage(0);
				CustomFuelMix part = CustomFuelSources.dissolve(single);
				if(part != null) sum.add(part);
			}
			if(sum.total() > 0) return sum;
		}
		return null;
	}

	private static Object[] inputsOf(IRecipe recipe) {
		if(recipe instanceof ShapedOreRecipe) return ((ShapedOreRecipe) recipe).getInput();
		if(recipe instanceof ShapelessOreRecipe) return ((ShapelessOreRecipe) recipe).getInput().toArray();
		if(recipe instanceof ShapedRecipes) return ((ShapedRecipes) recipe).recipeItems;
		if(recipe instanceof ShapelessRecipes) return ((ShapelessRecipes) recipe).recipeItems.toArray();
		return null;
	}
}
