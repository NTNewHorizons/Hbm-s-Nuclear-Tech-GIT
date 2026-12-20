package com.hbm.handler.nei;

import static codechicken.lib.gui.GuiDraw.drawTexturedModalRect;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedList;
import java.util.List;

import com.hbm.config.ClientConfig;
import com.hbm.handler.imc.ICompatNHNEI;
import com.hbm.interfaces.NotableComments;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;
import com.hbm.inventory.recipes.loader.IDynamicRecipe;
import com.hbm.inventory.recipes.loader.IDynamicRecipe.Variant;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemBlueprints;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.lib.RefStrings;

import codechicken.nei.NEIServerUtils;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.TemplateRecipeHandler;
import net.minecraft.block.Block;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.item.ItemStack;
import com.hbm.util.i18n.I18nUtil;

@NotableComments
public abstract class NEIGenericRecipeHandler extends TemplateRecipeHandler implements ICompatNHNEI {

	public LinkedList<RecipeTransferRect> transferRectsRec = new LinkedList<RecipeTransferRect>();
	public LinkedList<RecipeTransferRect> transferRectsGui = new LinkedList<RecipeTransferRect>();
	public LinkedList<Class<? extends GuiContainer>> guiRec = new LinkedList<Class<? extends GuiContainer>>();
	public LinkedList<Class<? extends GuiContainer>> guiGui = new LinkedList<Class<? extends GuiContainer>>();

	public final String displayName;
	public final GenericRecipes recipeSet;
	public final ItemStack[] machines;

	public NEIGenericRecipeHandler(String displayName, GenericRecipes recipeSet, Block... machines) {
		ItemStack[] machineStacks = new ItemStack[machines.length];
		for(int i = 0; i < machines.length; i++) machineStacks[i] = new ItemStack(machines[i]);
		this.displayName = displayName;
		this.recipeSet = recipeSet;
		this.machines = machineStacks;
	}

	public NEIGenericRecipeHandler(String displayName, GenericRecipes recipeSet, ItemStack... machines) {
		this.displayName = displayName;
		this.recipeSet = recipeSet;
		this.machines = machines;
	}

	public class RecipeSet extends TemplateRecipeHandler.CachedRecipe {

		protected GenericRecipe recipe;
		protected PositionedStack[] input;
		protected PositionedStack[] output;
		protected PositionedStack machine;
		protected PositionedStack template;
		/** Dynamic recipes: the first input and the outputs show the same variant at the same time */
		protected List<PositionedStack> linked = new ArrayList<>();

		public RecipeSet(GenericRecipe recipe) {
			this(recipe, null, false);
		}

		/** focus: the item looked up (output or ingredient), a dynamic recipe then only shows the variants with it */
		public RecipeSet(GenericRecipe recipe, ItemStack focus, boolean focusIsOutput) {
			this.recipe = recipe;
			int inputSize = 0;
			int outputSize = 0;

			if(recipe.inputItem != null) inputSize += recipe.inputItem.length; // sure a ternary is "less code" but is it more readable? no? thought so
			if(recipe.inputFluid != null) inputSize += recipe.inputFluid.length;
			if(recipe.outputItem != null) outputSize += recipe.outputItem.length;
			if(recipe.outputFluid != null) outputSize += recipe.outputFluid.length;

			int inputOffset = getInputXOffset(recipe, inputSize);
			int outputOffset = getOutputXOffset(recipe, outputSize);
			int machineOffset = getMachineXOffset(recipe);

			this.input = new PositionedStack[inputSize];
			int[][] inPos = getInputSlotPositions(inputSize);
			inputSize = 0; // just gonna reuse this because fuck it why not

			if(recipe.inputItem != null) for(int i = 0; i < recipe.inputItem.length; i++) {
				this.input[i] = new PositionedStack(recipe.inputItem[i].extractForNEI(), inPos[i][0] + inputOffset, inPos[i][1]);
				inputSize = i + 1;
			}
			if(recipe.inputFluid != null) for(int i = 0; i < recipe.inputFluid.length; i++) {
				this.input[inputSize + i] = new PositionedStack(ItemFluidIcon.make(recipe.inputFluid[i]), inPos[inputSize + i][0] + inputOffset, inPos[inputSize + i][1]);
			}

			int[][] outPos = getOutputSlotPositions(outputSize);
			this.output = new PositionedStack[outputSize];
			outputSize = 0;

			if(recipe.outputItem != null) for(int i = 0; i < recipe.outputItem.length; i++) {
				this.output[i] = new PositionedStack(recipe.outputItem[i].getAllPossibilities(), outPos[i][0] + outputOffset, outPos[i][1]);
				outputSize = i + 1;
			}
			if(recipe.outputFluid != null) for(int i = 0; i < recipe.outputFluid.length; i++) {
				this.output[outputSize + i] = new PositionedStack(ItemFluidIcon.make(recipe.outputFluid[i]), outPos[outputSize + i][0] + outputOffset, outPos[outputSize + i][1]);
			}

			if(recipe.isPooled()) {
				String[] pools = recipe.getPools();
				ItemStack[] blueprints = new ItemStack[pools.length];
				for(int i = 0; i < pools.length; i++) blueprints[i] = ItemBlueprints.make(pools[i]);
				this.template = new PositionedStack(blueprints, 75 + machineOffset, 10);
			}

			ItemStack[] machineStacks = getMachines(recipe);
			this.machine = new PositionedStack(machineStacks, 75 + machineOffset, template == null ? 31 : 38);

			if(recipe instanceof IDynamicRecipe && recipe.inputItem != null && recipe.inputItem.length > 0 && recipe.outputItem != null) {
				List<Variant> variants = variantsWith(((IDynamicRecipe) recipe).getNEIVariants(), focus, focusIsOutput);
				if(!variants.isEmpty()) {
					List<ItemStack> in = new ArrayList<>();
					for(Variant v : variants) in.add(v.inputs[0]);
					this.input[0] = new PositionedStack(in, this.input[0].relx, this.input[0].rely, false);
					linked.add(this.input[0]);
					for(int i = 0; i < Math.min(recipe.outputItem.length, variants.get(0).outputs.length); i++) {
						List<ItemStack> out = new ArrayList<>();
						for(Variant v : variants) out.add(v.outputs[i]);
						this.output[i] = new PositionedStack(out, this.output[i].relx, this.output[i].rely, false);
						linked.add(this.output[i]);
					}
				}
			}
		}

		private List<PositionedStack> link(List<PositionedStack> stacks) {
			for(PositionedStack stack : linked) stack.setPermutationToRender((cycleticks / 20) % stack.items.length);
			return stacks;
		}

		@Override public List<PositionedStack> getIngredients() { return link(getCycledIngredients(cycleticks / 20, Arrays.asList(this.input))); }
		@Override public PositionedStack getResult() { return null; }

		@Override
		public List<PositionedStack> getOtherStacks() {
			List<PositionedStack> other = new ArrayList();
			for(int i = 0; i < this.output.length; i++) other.add(this.output[i]);
			other.add(this.machine);
			if(this.template != null) other.add(this.template);
			return link(getCycledIngredients(cycleticks / 20, other));
		}
	}

	/** The variants that contain the looked up item, all of them if none does (it is one of the fixed inputs) */
	protected static List<Variant> variantsWith(List<Variant> variants, ItemStack focus, boolean focusIsOutput) {
		if(focus == null) return variants;
		List<Variant> list = new ArrayList<>();
		for(Variant v : variants) {
			ItemStack[] stacks = focusIsOutput ? v.outputs : v.inputs;
			for(ItemStack stack : stacks) if(stack != null && NEIServerUtils.areStacksSameTypeCrafting(stack, focus)) { list.add(v); break; }
		}
		return list.isEmpty() ? variants : list;
	}

	@Override public String getRecipeName() { return I18nUtil.resolveKey(this.displayName); }
	@Override public ItemStack[] getMachinesForRecipe() { return machines; }
	@Override public String getGuiTexture() { return RefStrings.MODID + ":textures/gui/nei/gui_nei.png"; }

	public int getInputXOffset(GenericRecipe recipe, int inputCount) { return 0; }
	public int getOutputXOffset(GenericRecipe recipe, int outputCount) { return 0; }
	public int getMachineXOffset(GenericRecipe recipe) { return 0; }
	public ItemStack[] getMachines(GenericRecipe recipe) { return this.machines; }

	// ✨ magic number vomit land ✨
	public int[][] getInputSlotPositions(int count) {

		if(count == 1) return new int[][] { {48, 24} };
		if(count == 2) return new int[][] { {30, 24}, {48, 24} };
		if(count == 3) return new int[][] { {12, 24}, {30, 24}, {48, 24} };
		if(count == 4) return new int[][] { {30, 15}, {48, 15}, {30, 33}, {48, 33} };
		if(count == 5) return new int[][] { {12, 15}, {30, 15}, {48, 15}, {12, 33}, {30, 33} };
		if(count == 6) return new int[][] { {12, 15}, {30, 15}, {48, 15}, {12, 33}, {30, 33}, {48, 33} };

		int[][] slots = new int[count][2];
		int cols = (count + 2) / 3;

		for(int i = 0; i < count; i++) {
			slots[i][0] = 12 + (i % cols) * 18 - (cols == 4 ? 18 : 0);
			slots[i][1] = 6 + (i / cols) * 18;
		}

		return slots;
	}

	public int[][] getOutputSlotPositions(int count) {
		switch(count) {
		case 1: return new int[][] {
			{102, 24}
		};
		case 2: return new int[][] {
			{102, 24},
			{120, 24}
		};
		case 3: return new int[][] {
			{102, 24},
			{120, 24},
			{138, 24}
		};
		case 4: return new int[][] {
			{102, 24 - 9},
			{120, 24 - 9},
			{102, 24 + 9},
			{120, 24 + 9}
		};
		case 5: return new int[][] {
			{102, 24 - 9}, {120, 24 - 9},
			{102, 24 + 9}, {120, 24 + 9},
			{138, 24},
		};
		case 6: return new int[][] {
			{102, 6}, {120, 6},
			{102, 24}, {120, 24},
			{102, 42}, {120, 42},
		};
		case 7: return new int[][] {
			{102, 6}, {120, 6},
			{102, 24}, {120, 24},
			{102, 42}, {120, 42},
			{138, 24},
		};
		case 8: return new int[][] {
			{102, 6}, {120, 6},
			{102, 24}, {120, 24},
			{102, 42}, {120, 42},
			{138, 24}, {138, 42},
		};
		}
		return new int[count][2];
	}

	@Override
	public void loadCraftingRecipes(ItemStack result) {

		outer: for(Object o : this.recipeSet.recipeOrderedList) {
			GenericRecipe recipe = (GenericRecipe) o;
			boolean hasMatch = false;
			boolean hide = ClientConfig.NEI_HIDE_SECRETS.get();

			if(hide && recipe.isPooled()) {
				String[] pools = recipe.getPools();
				for(String pool : pools) if(pool.startsWith(GenericRecipes.POOL_PREFIX_SECRET)) continue outer;
			}
			if(com.hbm.inventory.recipes.LithographyRecipes.isHiddenFromNEI(recipe)) continue; // the digamma branch is a secret

			if(hide && recipe.inputItem != null) for(AStack astack : recipe.inputItem) for(ItemStack stack : astack.extractForNEI()) {
				if(ModItems.excludeNEI.contains(stack.getItem())) continue outer;
			}
			if(recipe.outputItem != null) for(IOutput output : recipe.outputItem) for(ItemStack stack : output.getAllPossibilities()) {
				if(hide && ModItems.excludeNEI.contains(stack.getItem())) continue outer;
				if(!(recipe instanceof IDynamicRecipe) && NEIServerUtils.areStacksSameTypeCrafting(stack, result)) hasMatch = true;
			}
			if(recipe instanceof IDynamicRecipe) for(Variant v : ((IDynamicRecipe) recipe).getNEIVariants()) for(ItemStack stack : v.outputs) {
				if(stack != null && NEIServerUtils.areStacksSameTypeCrafting(stack, result)) hasMatch = true;
			}
			if(recipe.outputFluid != null) for(FluidStack fluid : recipe.outputFluid) {
				if(areItemsAndMetaEqual(ItemFluidIcon.make(fluid), result)) hasMatch = true;
			}

			if(hasMatch) this.arecipes.add(new RecipeSet(recipe, result, true));
		}
	}

	/** load all */
	@Override
	public void loadCraftingRecipes(String outputId, Object... results) {

		if(outputId.equals(getRecipeID())) {

			outer: for(Object o : this.recipeSet.recipeOrderedList) {
				GenericRecipe recipe = (GenericRecipe) o;
				boolean hide = ClientConfig.NEI_HIDE_SECRETS.get();

				if(hide && recipe.isPooled()) {
					String[] pools = recipe.getPools();
					for(String pool : pools) if(pool.startsWith(GenericRecipes.POOL_PREFIX_SECRET)) continue outer;
				}
				if(com.hbm.inventory.recipes.LithographyRecipes.isHiddenFromNEI(recipe)) continue; // the digamma branch is a secret

				if(hide && recipe.inputItem != null) for(AStack astack : recipe.inputItem) for(ItemStack stack : astack.extractForNEI())
					if(ModItems.excludeNEI.contains(stack.getItem())) continue outer;
				if(hide && recipe.outputItem != null) for(IOutput output : recipe.outputItem) for(ItemStack stack : output.getAllPossibilities())
					if(ModItems.excludeNEI.contains(stack.getItem())) continue outer;

				this.arecipes.add(new RecipeSet(recipe));
			}

		} else {
			super.loadCraftingRecipes(outputId, results);
		}
	}

	@Override
	public void loadUsageRecipes(String inputId, Object... ingredients) {
		if(inputId.equals(getRecipeID())) {
			loadCraftingRecipes(getRecipeID(), new Object[0]);
		} else {
			super.loadUsageRecipes(inputId, ingredients);
		}
	}

	@Override
	public void loadUsageRecipes(ItemStack ingredient) {

		outer: for(Object o : this.recipeSet.recipeOrderedList) {
			GenericRecipe recipe = (GenericRecipe) o;
			boolean hasMatch = false;
			boolean hide = ClientConfig.NEI_HIDE_SECRETS.get();

			if(hide && recipe.isPooled()) {
				String[] pools = recipe.getPools();
				for(String pool : pools) if(pool.startsWith(GenericRecipes.POOL_PREFIX_SECRET)) continue outer;
			}
			if(com.hbm.inventory.recipes.LithographyRecipes.isHiddenFromNEI(recipe)) continue; // the digamma branch is a secret

			if(recipe.inputItem != null) for(AStack astack : recipe.inputItem) for(ItemStack stack : astack.extractForNEI()) {
				if(hide && ModItems.excludeNEI.contains(stack.getItem())) continue outer;
				if(NEIServerUtils.areStacksSameTypeCrafting(stack, ingredient)) hasMatch = true;
			}
			if(recipe.inputFluid != null) for(FluidStack fluid : recipe.inputFluid) {
				if(areItemsAndMetaEqual(ItemFluidIcon.make(fluid), ingredient)) hasMatch = true;
			}
			if(hide && recipe.outputItem != null) for(IOutput output : recipe.outputItem) for(ItemStack stack : output.getAllPossibilities()) {
				if(ModItems.excludeNEI.contains(stack.getItem())) continue outer;
			}

			if(hasMatch) this.arecipes.add(new RecipeSet(recipe, ingredient, false));
		}
	}

	public static boolean areItemsAndMetaEqual(ItemStack sta1, ItemStack sta2) {
		return sta1.getItem() == sta2.getItem() && sta1.getItemDamage() == sta2.getItemDamage();
	}

	@Override
	public void loadTransferRects() {
		transferRectsGui = new LinkedList<RecipeTransferRect>();
		guiGui = new LinkedList<Class<? extends GuiContainer>>();
		transferRects.add(new RecipeTransferRect(new Rectangle(147, 1, 18, 18), getRecipeID()));
		RecipeTransferRectHandler.registerRectsToGuis(getRecipeTransferRectGuis(), transferRects);
	}

	@Override
	public void drawBackground(int recipe) {
		super.drawBackground(recipe);

		RecipeSet rec = (RecipeSet) this.arecipes.get(recipe);

		for(PositionedStack pos : rec.input) drawTexturedModalRect(pos.relx - 1, pos.rely - 1, 5, 87, 18, 18);
		for(PositionedStack pos : rec.output) drawTexturedModalRect(pos.relx - 1, pos.rely - 1, 5, 87, 18, 18);

		if(rec.template == null) {
			drawTexturedModalRect(74 + this.getMachineXOffset(rec.recipe), 14, 59, 87, 18, 36);
		} else {
			drawTexturedModalRect(74 + this.getMachineXOffset(rec.recipe), 7, 77, 87, 18, 50);
		}
	}

	@Override
	public void drawExtras(int recipe) {
		RecipeSet rec = (RecipeSet) this.arecipes.get(recipe);
		rec.recipe.printNEIExtras();
	}
}
