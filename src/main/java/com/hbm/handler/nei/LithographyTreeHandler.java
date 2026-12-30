package com.hbm.handler.nei;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.inventory.recipes.AssemblyMachineRecipes;
import com.hbm.inventory.recipes.ChemicalPlantRecipes;
import com.hbm.inventory.recipes.CyclotronRecipes;
import com.hbm.inventory.recipes.LithographExposureRecipes;
import com.hbm.inventory.recipes.LithographyRecipes;
import com.hbm.inventory.recipes.LithographyRecipes.CrystalKind;
import com.hbm.inventory.recipes.LithographyRecipes.Prep;
import com.hbm.inventory.recipes.ShredderRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutput;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.items.machine.ItemLithoCrystal;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.util.ChipQuality;
import com.hbm.util.Tuple.Pair;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.item.ItemStack;

/**
 * The whole chain of a crystal kind as a flow diagram, top to bottom like the bedrock ore chart: the bare wafer, then
 * every layer with its preparation (implant, anneal, passivate, polish), coating, exposure and etching. Below: every
 * quality, up to the chip or the recycling. Amounts and fluids come from the recipes since the config can change them.
 */
public class LithographyTreeHandler extends NEIDiagramHandler {

	private static final String KEY = "ntmLithographyTree";

	// process rows, input slots are packed 18px apart like the regular handler
	private static final int SLOT = 18, INPUT = 13;
	private static final int RIGHT_EDGE = 166;
	private static final int MACHINE = 61, OUTPUT = 87;
	/** Base machine and output positions for three inputs, shifted right for wider rows */
	private static final int MACHINE_WIDE = 76, OUTPUT_WIDE = 103;
	private static final int INPUTS_PER_ROW = 5;
	/** Exposure has three packed input slots like the regular photolithography handler: coolant, crystal, wafer */
	private static final int EXPOSE_FLUID = 13, EXPOSE_CRYSTAL = 31, EXPOSE_WAFER = 49, EXPOSE_MACHINE = 76, EXPOSE_OUTPUT = 103;
	private static final int Y_TOP = 36, ROW_STEP = 34, LAYER_GAP = 58;

	// qualities
	private static final int X_WAFER = 23, X_DICE = 49, X_CRYSTAL = 75, X_PACK = 101, X_CHIP = 127;
	private static final int ROW = 46, BRANCH_STEP = 28;

	public class Tree extends Diagram {

		private final CrystalKind kind;
		private final ChipQuality[] qualities;
		private int y;
		private int bottom;
		/** Center of the output slot of the current row, exposure has its own columns */
		private int outputX = OUTPUT;
		/** Vertical room the current row needs, larger when inputs wrap onto a second line */
		private int rowStep = ROW_STEP;

		public Tree(CrystalKind kind) {
			this.kind = kind;
			this.qualities = LithographyRecipes.finalQualities(kind);
			text(I18nUtil.resolveKey(kind.getUnlocalized()), 4, 4);
			addProcess();
		}

		private String id() {
			return LithographyRecipes.id(kind);
		}

		private void addProcess() {
			int layers = kind.getLayers();
			ItemStack bare = ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);

			y = Y_TOP;
			step(recipeInputs("ass.lithoWafer." + id(), AssemblyMachineRecipes.INSTANCE), ModBlocks.machine_assembly_machine,
					"lithography.nei.bare", bare, "lithography.nei.bare", y);

			for(int layer = 0; layer < layers; layer++) {
				nextLayer();

				Prep prep = LithographyRecipes.prep(kind, layer);
				if(prep != Prep.NONE) {
					addPrep(prep, layer);
					advance();
				}

				ItemStack coatIn = ItemLithoWafer.make(kind, layer, LithographyRecipes.coatInputPhase(kind, layer), ChipQuality.NONE);
				ItemStack coated = ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE);
				List<Object> coatInputs = new ArrayList<>();
				coatInputs.add(coatIn);
				coatInputs.addAll(recipeInputs("chem.lithoCoat." + id() + "." + layer, ChemicalPlantRecipes.INSTANCE));
				step(coatInputs, ModBlocks.machine_chemical_plant, "lithography.nei.coat", coated, "lithography.nei.coat", y);
				advance(EXPOSE_WAFER);

				Object exposed = exposedOutput(layer);
				exposeStep(coated, exposed);
				advance();

				Object etched = etchedOutput(layer);
				String etchName = "chem.lithoEtch." + id() + "." + (layer + 1 < layers ? String.valueOf(layer + 1) : LithographyRecipes.id(qualities[0]));
				List<Object> etchInputs = new ArrayList<>();
				etchInputs.add(exposed);
				etchInputs.addAll(recipeInputs(etchName, ChemicalPlantRecipes.INSTANCE));
				step(etchInputs, ModBlocks.machine_chemical_plant, "lithography.nei.etch", etched, "lithography.nei.etch", y);
			}

			addResults(y);
		}

		private void addPrep(Prep prep, int layer) {
			ItemStack clean = ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);
			ItemStack out = ItemLithoWafer.make(kind, layer, prep.phase, ChipQuality.NONE);
			List<Object> inputs = new ArrayList<>();
			inputs.add(clean);
			switch(prep) {
			case ANNEAL:
				step(inputs, ModBlocks.machine_electric_furnace_off, "lithography.nei.anneal", out, "lithography.nei.anneal", y);
				break;
			case PASSIVATE:
				inputs.addAll(recipeInputs("chem.lithoPassivate." + id() + "." + layer, ChemicalPlantRecipes.INSTANCE));
				step(inputs, ModBlocks.machine_chemical_plant, "lithography.nei.passivate", out, "lithography.nei.passivate", y);
				break;
			case POLISH:
				inputs.addAll(recipeInputs("ass.lithoPolish." + id() + "." + layer, AssemblyMachineRecipes.INSTANCE));
				step(inputs, ModBlocks.machine_assembly_machine, "lithography.nei.polish", out, "lithography.nei.polish", y);
				break;
			case IMPLANT:
				inputs.add(implantInput(layer));
				step(inputs, ModBlocks.machine_cyclotron, "lithography.nei.implant", out, "lithography.nei.implant", y);
				break;
			default:
				break;
			}
		}

		/** Each ingredient gets its own slot, followed by the machine and resulting wafer */
		private void step(List<Object> inputs, Block machineBlock, String tooltip, Object output, String label, int rowY) {
			int count = inputs.size();
			int top = Math.min(count, INPUTS_PER_ROW);
			int extraWidth = Math.max(0, top - 3) * SLOT;
			int machineX = top >= 3 ? MACHINE_WIDE + extraWidth : MACHINE;
			int resultX = top >= 3 ? OUTPUT_WIDE + extraWidth : OUTPUT;
			if(top == 1) machineX = (INPUT + resultX) / 2;
			outputX = resultX;
			rowStep = ROW_STEP + Math.max(0, count - 1) / INPUTS_PER_ROW * SLOT * 2;

			for(int i = 0; i < count; i++) {
				int x = INPUT + i % INPUTS_PER_ROW * SLOT;
				int inputY = rowY + i / INPUTS_PER_ROW * SLOT;
				item(inputs.get(i), x, inputY);
				if(i >= top && ((i + 1) % INPUTS_PER_ROW == 0 || i + 1 == count)) line(x + 9, inputY, machineX, inputY);
			}
			arrow(INPUT + (Math.max(top, 1) - 1) * SLOT + 9, rowY, machineX - 9, rowY);
			if(count > top) {
				int lastInputY = rowY + (count - 1) / INPUTS_PER_ROW * SLOT;
				arrow(machineX, lastInputY, machineX, rowY + 9);
			}
			machine(machineBlock, tooltip, machineX, rowY);
			arrow(machineX + 9, rowY, resultX - 9, rowY);
			item(output, resultX, rowY);
			if(rowY == Y_TOP) text(I18nUtil.resolveKey(label), INPUT - 9, rowY - 20);
			else if(top <= 3) stepLabel(label, resultX + 13, rowY - 4);
		}

		/** Exposure row with three packed inputs: a slot cycling coolants, the laser crystal and the coated wafer */
		private void exposeStep(ItemStack coated, Object output) {
			outputX = EXPOSE_OUTPUT;
			rowStep = ROW_STEP;
			ItemStack[] coolants = LithographExposureRecipes.getCoolants();
			if(coolants.length > 0) item(coolants, EXPOSE_FLUID, y);
			item(LithographyRecipes.getLaserCrystal(kind), EXPOSE_CRYSTAL, y);
			item(coated, EXPOSE_WAFER, y);
			arrow(EXPOSE_WAFER + 9, y, EXPOSE_MACHINE - 9, y);
			machine(ModBlocks.machine_lithograph, "lithography.nei.expose", EXPOSE_MACHINE, y);
			arrow(EXPOSE_MACHINE + 9, y, EXPOSE_OUTPUT - 9, y);
			item(output, EXPOSE_OUTPUT, y);
			stepLabel("lithography.nei.expose", EXPOSE_OUTPUT + 13, y - 4);
		}

		private void stepLabel(String key, int x, int y) {
			String label = I18nUtil.resolveKey(key);
			FontRenderer font = Minecraft.getMinecraft().fontRenderer;
			int width = RIGHT_EDGE - x;
			if(font.getStringWidth(label) > width) label = font.trimStringToWidth(label, width - font.getStringWidth("...")) + "...";
			text(label, x, y);
		}

		/** The wafer produced in this row is carried over into the next row */
		private void advance() {
			advance(INPUT);
		}

		private void advance(int waferX) {
			advanceTo(y + rowStep, waferX);
		}

		/** Next layer, to be called while y is the previous row */
		private void nextLayer() {
			advanceTo(y + Math.max(LAYER_GAP, rowStep), INPUT);
		}

		private void advanceTo(int nextY, int waferX) {
			int mid = y + rowStep / 2 - 1;
			line(outputX, y + 9, outputX, mid);
			line(outputX, mid, waferX, mid);
			arrow(waferX, mid, waferX, nextY - 9);
			y = nextY;
		}

		private Object exposedOutput(int layer) {
			int layers = kind.getLayers();
			if(layer + 1 < layers) return ItemLithoWafer.make(kind, layer + 1, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.NONE);
			ItemStack[] out = new ItemStack[qualities.length];
			for(int i = 0; i < qualities.length; i++) out[i] = ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, qualities[i]);
			return out;
		}

		private Object etchedOutput(int layer) {
			int layers = kind.getLayers();
			if(layer + 1 < layers) return ItemLithoWafer.make(kind, layer + 1, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);
			ItemStack[] out = new ItemStack[qualities.length];
			for(int i = 0; i < qualities.length; i++) out[i] = ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_CLEAN, qualities[i]);
			return out;
		}

		/** The particle used by the cyclotron recipe for this wafer, read from the recipe since it can be configured */
		private Object implantInput(int layer) {
			int target = ItemLithoWafer.encode(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE);
			for(Map.Entry<Pair<ComparableStack, AStack>, Pair<ItemStack, Integer>> entry : CyclotronRecipes.recipes.entrySet()) {
				AStack ingredient = entry.getKey().getValue();
				if(ingredient instanceof ComparableStack) {
					ComparableStack stack = (ComparableStack) ingredient;
					if(stack.item == ModItems.litho_wafer && stack.meta == target) return entry.getKey().getKey().toStack();
				}
			}
			return new ItemStack(kind == CrystalKind.DIGAMMA ? ModItems.part_plutonium : ModItems.part_carbon);
		}

		private void addResults(int lastRow) {
			int qualityY = lastRow + Math.max(LAYER_GAP, rowStep);
			int trunkY = lastRow + rowStep / 2 - 1;
			line(outputX, lastRow + 9, outputX, trunkY);
			line(outputX, trunkY, 5, trunkY);
			int trunkEnd = trunkY;

			for(ChipQuality quality : qualities) {
				int rowY = qualityY;
				line(5, trunkEnd, 5, rowY);
				trunkEnd = rowY;
				arrow(5, rowY, X_WAFER - 9, rowY);
				item(ItemLithoWafer.make(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, quality), X_WAFER, rowY);
				text(I18nUtil.resolveKey(quality.getUnlocalized()), X_WAFER - 9, rowY - 22);

				if(quality == ChipQuality.DAMAGED) {
					addDamaged(rowY);
				} else {
					addChip(quality, rowY);
				}
				qualityY = rowY + ROW;
			}
		}

		/** Dicing and packaging */
		private void addChip(ChipQuality quality, int y) {
			EnumCircuitType[] types = LithographyRecipes.getChips(kind);
			ItemStack[] chips = new ItemStack[types.length];
			for(int i = 0; i < types.length; i++) chips[i] = LithographyRecipes.packagedChip(types[i], quality);

			line(X_WAFER + 9, y, X_DICE - 9, y);
			machine(ModBlocks.machine_assembly_machine, "autoswitch.lithoDice", X_DICE, y);
			arrow(X_DICE + 9, y, X_CRYSTAL - 9, y);
			item(LithographyRecipes.dicedCrystals(kind, quality), X_CRYSTAL, y);
			line(X_CRYSTAL + 9, y, X_PACK - 9, y);
			machine(ModBlocks.machine_assembly_machine, "autoswitch.lithoPackage", X_PACK, y);
			arrow(X_PACK + 9, y, X_CHIP - 9, y);
			item(chips, X_CHIP, y);
		}

		/** What can be done with a damaged wafer, one branch below the other */
		private void addDamaged(int y) {
			int row = y;
			GenericRecipe strip = ChemicalPlantRecipes.INSTANCE.recipeNameMap.get("chem.lithoStrip." + id());
			if(strip != null) {
				branch(ModBlocks.machine_chemical_plant, "autoswitch.lithoStrip", ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE), y, row);
				if(strip.outputItem[0] instanceof ChanceOutput) text(Math.round(((ChanceOutput) strip.outputItem[0]).chance * 100) + "%", X_CRYSTAL + 11, y - 4);
				row += BRANCH_STEP;
			}
			ItemStack shredded = ShredderRecipes.getShredderResult(ItemLithoWafer.make(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED));
			if(shredded != null) {
				branch(ModBlocks.machine_shredder, null, shredded, y, row);
				row += BRANCH_STEP;
			}
			CrystalKind lower = kind.getLowerKind();
			if(lower != null) {
				branch(ModBlocks.machine_assembly_machine, null, ItemLithoWafer.make(lower, lower.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE), y, row);
			}
		}

		private void branch(Block block, String step, ItemStack result, int from, int y) {
			if(y != from) line(X_WAFER, from + 9, X_WAFER, y);
			line(X_WAFER + (y == from ? 9 : 0), y, X_DICE - 9, y);
			machine(block, step, X_DICE, y);
			arrow(X_DICE + 9, y, X_CRYSTAL - 9, y);
			item(result, X_CRYSTAL, y);
		}

		/** Every ingredient of a recipe except the wafer itself, one entry per ingredient; alternatives cycle in their own slot */
		private List<Object> recipeInputs(String recipeName, GenericRecipes<GenericRecipe> set) {
			List<Object> list = new ArrayList<>();
			GenericRecipe recipe = set.recipeNameMap.get(recipeName);
			if(recipe != null) {
				if(recipe.inputItem != null) for(AStack stack : recipe.inputItem) {
					if(stack instanceof ComparableStack && ((ComparableStack) stack).item == ModItems.litho_wafer) continue;
					List<ItemStack> extracted = stack.extractForNEI();
					if(extracted.size() == 1) list.add(extracted.get(0));
					else if(extracted.size() > 1) list.add(extracted.toArray(new ItemStack[0]));
				}
				if(recipe.inputFluid != null) for(FluidStack fluid : recipe.inputFluid) list.add(ItemFluidIcon.make(fluid));
			}
			return list;
		}

		@Override protected void item(Object stack, int x, int y) {
			super.item(stack, x, y);
			bottom = Math.max(bottom, y + 9);
		}

		@Override protected void machine(ItemStack stack, int x, int y) {
			super.machine(stack, x, y);
			bottom = Math.max(bottom, y + 9);
		}

		@Override protected void text(String value, int x, int y) {
			super.text(value, x, y);
			bottom = Math.max(bottom, y + 11);
		}

		public int height() {
			return Math.max(80, bottom + 8);
		}
	}

	/** The kind a wafer, crystal or finished chip belongs to, null for everything else */
	private static CrystalKind kindOf(ItemStack stack) {
		if(stack.getItem() == ModItems.litho_wafer) return ItemLithoWafer.getKind(stack);
		if(stack.getItem() == ModItems.litho_crystal) return ItemLithoCrystal.getKind(stack.getItemDamage());
		if(stack.getItem() == ModItems.circuit) {
			for(CrystalKind kind : CrystalKind.values()) for(EnumCircuitType type : LithographyRecipes.getChips(kind)) if(type.ordinal() == stack.getItemDamage()) return kind;
		}
		return null;
	}

	private void addTree(CrystalKind kind) {
		if(kind == null || LithographyRecipes.isHiddenFromNEI(kind)) return;
		this.arecipes.add(new Tree(kind));
	}

	@Override
	protected void addAll() {
		for(CrystalKind kind : CrystalKind.values()) addTree(kind);
	}

	@Override
	protected void addFor(ItemStack stack, boolean usage) {
		if(!usage || stack.getItem() == ModItems.litho_wafer || stack.getItem() == ModItems.litho_crystal) addTree(kindOf(stack));
	}

	@Override
	public void loadTransferRects() {
		transferRects.add(new RecipeTransferRect(new Rectangle(2, 0, 158, 12), KEY));
	}

	@Override public String getRecipeName() { return I18nUtil.resolveKey("lithography.nei.tree"); }
	@Override public ItemStack[] getMachinesForRecipe() { return new ItemStack[] {new ItemStack(ModBlocks.machine_lithograph)}; }
	@Override public String getRecipeID() { return KEY; }
	@Override public int getRecipeHeight() { return 1050; }
	@Override public int getRecipeHeight(int recipe) { return ((Tree) this.arecipes.get(recipe)).height(); }
}
