package com.hbm.handler.nei;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.handler.imc.ICompatNHNEI;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.lib.RefStrings;
import com.hbm.util.ChipQuality;
import com.hbm.util.i18n.I18nUtil;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.TemplateRecipeHandler;
import net.minecraft.item.ItemStack;

/**
 * The whole chain of a crystal kind on one page. Top: coating, exposure and etching, cycling through the layers.
 * Below: dicing and packaging, one row per quality.
 */
public class LithographyTreeHandler extends TemplateRecipeHandler implements ICompatNHNEI {

	private static final String KEY = "ntmLithographyTree";
	private static final int LEFT = 6;
	private static final int STEP = 22;
	private static final int LAYER_Y = 28;
	private static final int QUALITY_Y = 54;
	private static final int ROW = 21;

	public class Tree extends CachedRecipe {

		private final CrystalKind kind;
		private final ChipQuality[] qualities;
		/** All stacks of the top row have one entry per layer, so they cycle together */
		private final List<PositionedStack> items = new ArrayList<>();
		private final List<PositionedStack> machines = new ArrayList<>();

		public Tree(CrystalKind kind) {
			this.kind = kind;
			this.qualities = LithographyRecipes.finalQualities(kind);
			int layers = kind.getLayers();
			ItemStack[] clean = new ItemStack[layers], coated = new ItemStack[layers], exposed = new ItemStack[layers], etched = new ItemStack[layers];
			for(int i = 0; i < layers; i++) {
				ChipQuality quality = i + 1 < layers ? ChipQuality.NONE : qualities[0];
				clean[i] = ItemLithoWafer.make(kind, i, i == 0 && kind.needsImplantation() ? ItemLithoWafer.PHASE_IMPLANTED : ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);
				coated[i] = ItemLithoWafer.make(kind, i, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE);
				exposed[i] = ItemLithoWafer.make(kind, i + 1, ItemLithoWafer.PHASE_EXPOSED, quality);
				etched[i] = ItemLithoWafer.make(kind, i + 1, ItemLithoWafer.PHASE_CLEAN, quality);
			}
			ItemStack chemplant = new ItemStack(ModBlocks.machine_chemical_plant);
			ItemStack assembler = new ItemStack(ModBlocks.machine_assembly_machine);
			add(items, clean, 0, 4);
			add(machines, chemplant, 1, 4);
			add(items, coated, 2, 4);
			add(machines, new ItemStack(ModBlocks.machine_lithograph), 3, 4);
			add(items, exposed, 4, 4);
			add(machines, chemplant, 5, 4);
			add(items, etched, 6, 4);
			add(items, LithographyRecipes.getLaserCrystal(kind), 3, LAYER_Y);

			EnumCircuitType[] types = LithographyRecipes.getChips(kind);
			for(int i = 0; i < qualities.length; i++) {
				int y = QUALITY_Y + i * ROW;
				ItemStack[] chips = new ItemStack[types.length];
				for(int j = 0; j < types.length; j++) chips[j] = LithographyRecipes.packagedChip(types[j], qualities[i]);
				add(items, ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_CLEAN, qualities[i]), 0, y);
				add(machines, assembler, 1, y);
				add(items, new ItemStack(ModItems.litho_crystal, qualities[i] == ChipQuality.PERFECT ? kind.dies * 2 : kind.dies, LithographyRecipes.encodeCrystal(kind, qualities[i])), 2, y);
				add(machines, assembler, 3, y);
				add(items, chips, 4, y);
			}
		}

		private void add(List<PositionedStack> list, Object stack, int column, int y) {
			list.add(new PositionedStack(stack, LEFT + column * STEP, y));
		}

		private int layer() {
			return cycleticks / 40 % kind.getLayers();
		}

		@Override
		public PositionedStack getResult() {
			return null;
		}

		@Override
		public List<PositionedStack> getOtherStacks() {
			List<PositionedStack> all = new ArrayList<>(items);
			all.addAll(machines);
			for(PositionedStack stack : all) stack.setPermutationToRender(cycleticks / 40 % stack.items.length);
			return all;
		}
	}

	/** The kind a wafer, crystal or finished chip belongs to, null for everything else */
	private static CrystalKind kindOf(ItemStack stack) {
		if(stack.getItem() == ModItems.litho_wafer) return ItemLithoWafer.getKind(stack);
		if(stack.getItem() == ModItems.litho_crystal) return LithographyRecipes.crystalKind(stack.getItemDamage());
		if(stack.getItem() == ModItems.circuit || stack.getItem() == ModItems.circuit_damaged) {
			for(CrystalKind kind : CrystalKind.values()) for(EnumCircuitType type : LithographyRecipes.getChips(kind)) if(type.ordinal() == stack.getItemDamage()) return kind;
		}
		return null;
	}

	private void addTree(CrystalKind kind) {
		if(kind == null || LithographyRecipes.isHiddenFromNEI(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE))) return;
		this.arecipes.add(new Tree(kind));
	}

	@Override
	public void loadCraftingRecipes(String outputId, Object... results) {
		if(outputId.equals(KEY)) {
			for(CrystalKind kind : CrystalKind.values()) addTree(kind);
		} else {
			super.loadCraftingRecipes(outputId, results);
		}
	}

	@Override
	public void loadCraftingRecipes(ItemStack result) {
		addTree(kindOf(result));
	}

	@Override
	public void loadUsageRecipes(String inputId, Object... ingredients) {
		if(inputId.equals(KEY)) loadCraftingRecipes(KEY);
		else super.loadUsageRecipes(inputId, ingredients);
	}

	@Override
	public void loadUsageRecipes(ItemStack ingredient) {
		if(ingredient.getItem() == ModItems.litho_wafer || ingredient.getItem() == ModItems.litho_crystal) addTree(kindOf(ingredient));
	}

	@Override
	public void loadTransferRects() {
		transferRects.add(new RecipeTransferRect(new Rectangle(LEFT - 1, LAYER_Y - 1, STEP * 3 - 4, 18), KEY));
	}

	@Override
	public void drawBackground(int recipe) {
		GuiDraw.changeTexture(getGuiTexture());
		for(PositionedStack stack : ((Tree) this.arecipes.get(recipe)).items) GuiDraw.drawTexturedModalRect(stack.relx - 1, stack.rely - 1, 5, 87, 18, 18);
	}

	@Override
	public void drawForeground(int recipe) { }

	@Override
	public void drawExtras(int recipe) {
		Tree tree = (Tree) this.arecipes.get(recipe);
		GuiDraw.drawString(I18nUtil.resolveKey("lithography.gui.layer", tree.layer() + 1, tree.kind.getLayers()), LEFT, LAYER_Y + 4, 0x404040, false);
		for(int i = 0; i < tree.qualities.length; i++) {
			GuiDraw.drawString(I18nUtil.resolveKey(tree.qualities[i].getUnlocalized()), LEFT + 5 * STEP, QUALITY_Y + i * ROW + 4, 0x404040, false);
		}
	}

	@Override public String getRecipeName() { return I18nUtil.resolveKey("lithography.nei.tree"); }
	@Override public ItemStack[] getMachinesForRecipe() { return new ItemStack[] {new ItemStack(ModBlocks.machine_lithograph)}; }
	@Override public String getRecipeID() { return KEY; }
	@Override public int getRecipeHeight() { return 120; }
	@Override public int recipiesPerPage() { return 1; }
	@Override public String getGuiTexture() { return RefStrings.MODID + ":textures/gui/nei/gui_nei.png"; }
}
