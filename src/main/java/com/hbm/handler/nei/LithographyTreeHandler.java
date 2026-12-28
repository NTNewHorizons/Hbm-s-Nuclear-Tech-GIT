package com.hbm.handler.nei;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.ModBlocks;
import com.hbm.handler.imc.ICompatNHNEI;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.recipes.CentrifugeRecipes;
import com.hbm.inventory.recipes.ChemicalPlantRecipes;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.ShredderRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutput;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.lib.RefStrings;
import com.hbm.tileentity.machine.TileEntityMachineLithograph.Exposure;
import com.hbm.util.ChipQuality;
import com.hbm.util.ItemStackUtil;
import com.hbm.util.i18n.I18nUtil;

import codechicken.lib.gui.GuiDraw;
import codechicken.nei.PositionedStack;
import codechicken.nei.recipe.TemplateRecipeHandler;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

/**
 * The whole chain of a crystal kind as a flow diagram. Top: the coating, exposure and etching loop, cycling through
 * the layers. Below: every quality, up to the chip or the recycling.
 * All coordinates are the centers of the slots.
 */
public class LithographyTreeHandler extends TemplateRecipeHandler implements ICompatNHNEI {

	private static final String KEY = "ntmLithographyTree";

	// loop
	private static final int X_BARE = 13, X_COAT = 47, X_COATED = 81, X_EXPOSE = 115, X_EXPOSED = 149;
	private static final int Y_INPUT = 10, Y_MAIN = 36, Y_ETCH = 62, Y_ETCHANT = 88;
	private static final int Y_TRUNK = 82, X_TRUNK = 5;
	// qualities
	private static final int X_WAFER = 23, X_DICE = 49, X_CRYSTAL = 75, X_PACK = 101, X_CHIP = 127;
	private static final int Y_QUALITY = 109, ROW = 32;
	private static final int Y_STEP = 26;

	private static final int LINE = 0xFF000000;
	private static final int TEXT = 0x404040;

	public class Tree extends CachedRecipe {

		private final CrystalKind kind;
		private final ChipQuality[] qualities;
		/** Stacks with one entry per layer cycle together */
		private final List<PositionedStack> items = new ArrayList<>();
		private final List<PositionedStack> machines = new ArrayList<>();
		/** x, y, width, height */
		private final List<int[]> lines = new ArrayList<>();
		private final List<String> labels = new ArrayList<>();
		private String stripChance;

		public Tree(CrystalKind kind) {
			this.kind = kind;
			this.qualities = LithographyRecipes.finalQualities(kind);
			addLoop();
			line(X_COATED, Y_ETCH + 9, X_COATED, Y_TRUNK);
			line(X_COATED, Y_TRUNK, X_TRUNK, Y_TRUNK);
			line(X_TRUNK, Y_TRUNK, X_TRUNK, rowY(qualities.length - 1));
			for(int i = 0; i < qualities.length; i++) {
				arrow(X_TRUNK, rowY(i), X_WAFER - 9, rowY(i));
				item(ItemLithoWafer.make(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, qualities[i]), X_WAFER, rowY(i));
				label(qualities[i]);
				if(qualities[i] == ChipQuality.DAMAGED) addDamaged(rowY(i));
				else addChip(qualities[i], rowY(i));
				if(qualities[i] == ChipQuality.IMPRECISE) addCentrifuge(rowY(i));
			}
		}

		private void addLoop() {
			int layers = kind.getLayers();
			ItemStack[] coated = new ItemStack[layers], exposed = new ItemStack[layers], etched = new ItemStack[layers];
			for(int i = 0; i < layers; i++) {
				ChipQuality quality = i + 1 < layers ? ChipQuality.NONE : qualities[0];
				coated[i] = ItemLithoWafer.make(kind, i, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE);
				exposed[i] = ItemLithoWafer.make(kind, i + 1, ItemLithoWafer.PHASE_EXPOSED, quality);
				etched[i] = ItemLithoWafer.make(kind, i + 1, ItemLithoWafer.PHASE_CLEAN, quality);
			}

			ItemStack bare = ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);
			if(kind.needsImplantation()) {
				item(bare, X_BARE, Y_INPUT);
				machine(ModBlocks.machine_cyclotron, null, X_BARE, Y_MAIN);
				arrow(X_BARE, Y_INPUT + 9, X_BARE, Y_MAIN - 9);
			} else {
				item(bare, X_BARE, Y_MAIN);
			}

			machine(ModBlocks.machine_chemical_plant, "autoswitch.lithoCoat", X_COAT, Y_MAIN);
			inputs(X_COAT, Y_INPUT, fluids("chem.lithoCoat." + id() + ".0"));
			arrow(X_COAT, Y_INPUT + 9, X_COAT, Y_MAIN - 9);
			arrow(X_BARE + 9, Y_MAIN, X_COAT - 9, Y_MAIN);
			item(coated, X_COATED, Y_MAIN);
			arrow(X_COAT + 9, Y_MAIN, X_COATED - 9, Y_MAIN);

			List<Object> beam = new ArrayList<>();
			beam.add(LithographyRecipes.getLaserCrystal(kind));
			List<ItemStack> coolants = new ArrayList<>();
			for(GenericRecipe recipe : LithographExposureRecipes.INSTANCE.recipeOrderedList) if(LithographExposureRecipes.coolantOf(recipe) != null) coolants.add(ItemFluidIcon.make(recipe.inputFluid[0]));
			if(!coolants.isEmpty()) beam.add(coolants.toArray(new ItemStack[0]));
			machine(ModBlocks.machine_lithograph, null, X_EXPOSE, Y_MAIN);
			inputs(X_EXPOSE, Y_INPUT, beam);
			arrow(X_EXPOSE, Y_INPUT + 9, X_EXPOSE, Y_MAIN - 9);
			arrow(X_COATED + 9, Y_MAIN, X_EXPOSE - 9, Y_MAIN);
			item(exposed, X_EXPOSED, Y_MAIN);
			arrow(X_EXPOSE + 9, Y_MAIN, X_EXPOSED - 9, Y_MAIN);

			machine(ModBlocks.machine_chemical_plant, "autoswitch.lithoEtch." + kind.getEtchant().getName().toLowerCase(Locale.US), X_EXPOSE, Y_ETCH);
			inputs(X_EXPOSE, Y_ETCHANT, fluids("chem.lithoEtch." + id() + "." + qualities[0].name().toLowerCase(Locale.US)));
			arrow(X_EXPOSE, Y_ETCHANT - 9, X_EXPOSE, Y_ETCH + 9);
			line(X_EXPOSED, Y_MAIN + 9, X_EXPOSED, Y_ETCH);
			arrow(X_EXPOSED, Y_ETCH, X_EXPOSE + 9, Y_ETCH);
			item(etched, X_COATED, Y_ETCH);
			arrow(X_EXPOSE - 9, Y_ETCH, X_COATED + 9, Y_ETCH);

			if(layers > 1) {
				line(X_COATED - 9, Y_ETCH, X_COAT, Y_ETCH);
				arrow(X_COAT, Y_ETCH, X_COAT, Y_MAIN + 9);
			}
		}

		private void label(ChipQuality quality) {
			String label = I18nUtil.resolveKey(quality.getUnlocalized());
			for(GenericRecipe recipe : LithographExposureRecipes.INSTANCE.recipeOrderedList) if(LithographExposureRecipes.coolantOf(recipe) != null) {
				label += ": " + LithographExposureRecipes.chance(new Exposure(recipe, kind, 0, 0), quality);
				break;
			}
			labels.add(label);
		}

		/** Dicing and packaging */
		private void addChip(ChipQuality quality, int y) {
			EnumCircuitType[] types = LithographyRecipes.getChips(kind);
			ItemStack[] chips = new ItemStack[types.length];
			for(int i = 0; i < types.length; i++) chips[i] = LithographyRecipes.packagedChip(types[i], quality);

			line(X_WAFER + 9, y, X_DICE - 9, y);
			machine(ModBlocks.machine_assembly_machine, "autoswitch.lithoDice", X_DICE, y);
			arrow(X_DICE + 9, y, X_CRYSTAL - 9, y);
			item(new ItemStack(ModItems.litho_crystal, quality == ChipQuality.PERFECT ? kind.dies * 2 : kind.dies, LithographyRecipes.encodeCrystal(kind, quality)), X_CRYSTAL, y);
			line(X_CRYSTAL + 9, y, X_PACK - 9, y);
			machine(ModBlocks.machine_assembly_machine, "autoswitch.lithoPackage", X_PACK, y);
			arrow(X_PACK + 9, y, X_CHIP - 9, y);
			item(chips, X_CHIP, y);
		}

		/** Recycling of chips nobody wants */
		private void addCentrifuge(int y) {
			ItemStack[] recycled = CentrifugeRecipes.getOutput(LithographyRecipes.packagedChip(kind.getChip(), ChipQuality.IMPRECISE));
			if(recycled == null) return;
			line(X_CHIP, y + 9, X_CHIP, y + Y_STEP - 9);
			machine(ModBlocks.machine_centrifuge, null, X_CHIP, y + Y_STEP);
			arrow(X_CHIP, y + Y_STEP + 9, X_CHIP, y + Y_STEP * 2 - 9);
			inputs(X_CHIP, y + Y_STEP * 2, Arrays.asList(recycled));
		}

		/** What can be done with a damaged wafer, one branch below the other */
		private void addDamaged(int y) {
			int row = y;
			GenericRecipe strip = ChemicalPlantRecipes.INSTANCE.recipeNameMap.get("chem.lithoStrip." + id());
			if(strip != null) {
				branch(ModBlocks.machine_chemical_plant, "autoswitch.lithoStrip", ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE), y, row);
				if(strip.outputItem[0] instanceof ChanceOutput) stripChance = Math.round(((ChanceOutput) strip.outputItem[0]).chance * 100) + "%";
				row += Y_STEP;
			}
			ItemStack shredded = ShredderRecipes.getShredderResult(ItemLithoWafer.make(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED));
			if(shredded != null) {
				branch(ModBlocks.machine_shredder, null, shredded, y, row);
				row += Y_STEP;
			}
			CrystalKind lower = kind.getLowerKind();
			if(lower != null) branch(ModBlocks.machine_assembly_machine, null, ItemLithoWafer.make(lower, lower.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE), y, row);
		}

		private void branch(Block block, String step, ItemStack result, int from, int y) {
			if(y != from) line(X_WAFER, from + 9, X_WAFER, y);
			line(X_WAFER + (y == from ? 9 : 0), y, X_DICE - 9, y);
			machine(block, step, X_DICE, y);
			arrow(X_DICE + 9, y, X_CRYSTAL - 9, y);
			item(result, X_CRYSTAL, y);
		}

		private String id() {
			return kind.name().toLowerCase(Locale.US);
		}

		private int rowY(int row) {
			return Y_QUALITY + row * ROW;
		}

		/** Fluids of a chemical plant recipe, taken from the recipe since the config can change it */
		private List<ItemStack> fluids(String recipeName) {
			List<ItemStack> list = new ArrayList<>();
			GenericRecipe recipe = ChemicalPlantRecipes.INSTANCE.recipeNameMap.get(recipeName);
			if(recipe != null && recipe.inputFluid != null) for(FluidStack fluid : recipe.inputFluid) list.add(ItemFluidIcon.make(fluid));
			return list;
		}

		private void item(Object stack, int x, int y) {
			items.add(new PositionedStack(stack, x - 8, y - 8));
		}

		/** A row of slots without gaps, centered on x */
		private void inputs(int x, int y, List<?> stacks) {
			for(int i = 0; i < stacks.size(); i++) if(stacks.get(i) != null) item(stacks.get(i), x + i * 18 - (stacks.size() - 1) * 9, y);
		}

		private void machine(Block block, String step, int x, int y) {
			ItemStack stack = new ItemStack(block);
			if(step != null) ItemStackUtil.addTooltipToStack(stack, I18nUtil.resolveKey(step));
			machines.add(new PositionedStack(stack, x - 8, y - 8));
		}

		private void line(int x1, int y1, int x2, int y2) {
			lines.add(new int[] {Math.min(x1, x2) - 1, Math.min(y1, y2) - 1, Math.abs(x1 - x2) + 2, Math.abs(y1 - y2) + 2});
		}

		/** A straight line with its head ending right before x2, y2 */
		private void arrow(int x1, int y1, int x2, int y2) {
			int dx = Integer.signum(x2 - x1), dy = Integer.signum(y2 - y1);
			int length = Math.abs(x2 - x1) + Math.abs(y2 - y1);
			for(int i = 0; i < length; i++) {
				int half = Math.min(length - i, i < length - 3 ? 1 : 3);
				int x = x1 + dx * i - (dx < 0 ? 1 : 0), y = y1 + dy * i - (dy < 0 ? 1 : 0);
				lines.add(dx != 0 ? new int[] {x, y - half, 1, half * 2} : new int[] {x - half, y, half * 2, 1});
			}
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
		if(stack.getItem() == ModItems.circuit) {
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
		transferRects.add(new RecipeTransferRect(new Rectangle(2, Y_ETCH + 5, 64, 12), KEY));
	}

	@Override
	public void drawBackground(int recipe) {
		Tree tree = (Tree) this.arecipes.get(recipe);
		for(int[] line : tree.lines) GuiDraw.drawRect(line[0], line[1], line[2], line[3], LINE);
		GL11.glColor4f(1F, 1F, 1F, 1F);
		GuiDraw.changeTexture(getGuiTexture());
		for(PositionedStack stack : tree.items) GuiDraw.drawTexturedModalRect(stack.relx - 1, stack.rely - 1, 5, 87, 18, 18);
	}

	@Override
	public void drawExtras(int recipe) {
		Tree tree = (Tree) this.arecipes.get(recipe);
		GuiDraw.drawString(I18nUtil.resolveKey("lithography.gui.layer", tree.layer() + 1, tree.kind.getLayers()), 4, Y_ETCH + 7, TEXT, false);
		for(int i = 0; i < tree.labels.size(); i++) GuiDraw.drawString(tree.labels.get(i), X_WAFER - 9, tree.rowY(i) - 19, TEXT, false);
		if(tree.stripChance != null) GuiDraw.drawString(tree.stripChance, X_CRYSTAL + 11, tree.rowY(tree.labels.size() - 1) - 4, TEXT, false);
	}

	@Override public String getRecipeName() { return I18nUtil.resolveKey("lithography.nei.tree"); }
	@Override public ItemStack[] getMachinesForRecipe() { return new ItemStack[] {new ItemStack(ModBlocks.machine_lithograph)}; }
	@Override public String getRecipeID() { return KEY; }
	@Override public int getRecipeHeight() { return 240; }
	@Override public int recipiesPerPage() { return 1; }
	@Override public String getGuiTexture() { return RefStrings.MODID + ":textures/gui/nei/gui_nei.png"; }
}
