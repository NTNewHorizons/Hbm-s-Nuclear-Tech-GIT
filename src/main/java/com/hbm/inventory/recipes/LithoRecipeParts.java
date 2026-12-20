package com.hbm.inventory.recipes;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.function.IntPredicate;

import com.google.gson.JsonArray;
import com.google.gson.stream.JsonWriter;
import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutput;
import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;
import com.hbm.inventory.recipes.loader.IDynamicRecipe;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/**
 * Building blocks of the unified lithography recipes: one recipe handles every layer and quality of a wafer or
 * crystal, the output is worked out from the input. They are registered after the recipe files are read
 * (registerPost), so they are never written to or read from the JSON configs.
 */
public class LithoRecipeParts {

	/** Matches one item by a metadata test, NEI cycles through every matching metadata (hidden ones excluded) */
	public static class MetaStack extends AStack {

		public final Item item;
		public final IntPredicate test;
		public final int maxMeta;
		private List<ItemStack> nei;

		public MetaStack(Item item, int stacksize, int maxMeta, IntPredicate test) {
			this.item = item;
			this.stacksize = stacksize;
			this.maxMeta = maxMeta;
			this.test = test;
		}

		@Override
		public boolean matchesRecipe(ItemStack stack, boolean ignoreSize) {
			if(stack == null || stack.getItem() != item) return false;
			if(!test.test(stack.getItemDamage())) return false;
			return ignoreSize || stack.stackSize >= this.stacksize;
		}

		@Override public AStack copy() { return new MetaStack(item, stacksize, maxMeta, test); }
		@Override public AStack copy(int stacksize) { return new MetaStack(item, stacksize, maxMeta, test); }

		@Override
		public List<ItemStack> extractForNEI() {
			if(nei == null) {
				List<ItemStack> list = new ArrayList<>();
				for(int meta = 0; meta <= maxMeta; meta++) {
					if(!test.test(meta)) continue;
					ItemStack stack = new ItemStack(item, stacksize, meta);
					if(!LithographyRecipes.isHiddenFromNEI(stack)) list.add(stack);
				}
				nei = list;
			}
			List<ItemStack> copy = new ArrayList<>();
			for(ItemStack stack : nei) copy.add(stack.copy());
			return copy;
		}

		@Override
		public int compareTo(AStack o) {
			return Integer.compare(System.identityHashCode(this), System.identityHashCode(o));
		}
	}

	/** A recipe that works the output out of its inputs (all item inputs must match first) */
	public static class DynamicRecipe extends GenericRecipe implements IDynamicRecipe {

		private final Function<ItemStack[], IOutput[]> outputs;

		public DynamicRecipe(String name, Function<ItemStack[], IOutput[]> outputs) {
			super(name);
			this.outputs = outputs;
		}

		@Override
		public IOutput[] getOutputs(ItemStack[] inputs) {
			if(inputs == null || this.inputItem == null || inputs.length < this.inputItem.length) return null;
			for(int i = 0; i < this.inputItem.length; i++) if(!this.inputItem[i].matchesRecipe(inputs[i], true)) return null;
			return outputs.apply(inputs);
		}
	}

	public static IOutput[] single(ItemStack stack) {
		return stack == null ? null : new IOutput[] {new ChanceOutput(stack)};
	}

	/**
	 * Display only output of a dynamic recipe: NEI and the recipe selector cycle through what it can make. Never
	 * collapsed by a machine (the machine asks the recipe for the real output), never serialized.
	 */
	public static class DisplayOutput implements IOutput {

		public final ItemStack[] possibilities;
		public final String label;

		/** label: lang key describing the rule (e.g. "same layer, coated") */
		public DisplayOutput(String label, List<ItemStack> possibilities) {
			this.label = label;
			List<ItemStack> shown = new ArrayList<>();
			for(ItemStack stack : possibilities) if(!LithographyRecipes.isHiddenFromNEI(stack)) shown.add(stack);
			this.possibilities = shown.toArray(new ItemStack[0]);
		}

		@Override public boolean possibleMultiOutput() { return true; }
		@Override public ItemStack collapse() { return possibilities.length > 0 ? possibilities[0].copy() : null; }
		@Override public ItemStack getSingle() { return null; }
		@Override public ItemStack[] getAllPossibilities() { return possibilities.length > 0 ? possibilities : new ItemStack[] {new ItemStack(com.hbm.items.ModItems.nothing)}; }
		@Override public void serialize(JsonWriter writer) throws IOException { throw new UnsupportedOperationException("dynamic lithography outputs are not serialized"); }
		@Override public void deserialize(JsonArray array) { }

		@Override
		public String[] getLabel() {
			return new String[] {EnumChatFormatting.GRAY + I18nUtil.resolveKey(label)};
		}
	}
}
