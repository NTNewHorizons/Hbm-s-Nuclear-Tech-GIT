package com.hbm.handler.nei;

import java.awt.Rectangle;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.material.MaterialShapes;
import com.hbm.inventory.material.Mats;
import com.hbm.inventory.material.NTMMaterial;
import com.hbm.inventory.material.NTMMaterial.SmeltingBehavior;
import com.hbm.inventory.recipes.ArcFurnaceRecipes;
import com.hbm.inventory.recipes.ArcFurnaceRecipes.ArcFurnaceRecipe;
import com.hbm.inventory.recipes.CentrifugeRecipes;
import com.hbm.inventory.recipes.CombinationRecipes;
import com.hbm.inventory.recipes.CrystallizerRecipes;
import com.hbm.inventory.recipes.CrystallizerRecipes.CrystallizerRecipe;
import com.hbm.inventory.recipes.ElectrolyserMetalRecipes;
import com.hbm.inventory.recipes.ElectrolyserMetalRecipes.ElectrolysisMetalRecipe;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.items.machine.ItemScraps;
import com.hbm.items.special.ItemBedrockOreBase;
import com.hbm.items.special.ItemBedrockOreNew;
import com.hbm.items.special.ItemBedrockOreNew.BedrockOreGrade;
import com.hbm.items.special.ItemBedrockOreNew.BedrockOreOutput;
import com.hbm.items.special.ItemBedrockOreNew.CelestialBedrockOre;
import com.hbm.items.special.ItemBedrockOreNew.CelestialBedrockOreType;
import com.hbm.tileentity.machine.TileEntityMachineOreSlopper;
import com.hbm.util.BobMathUtil;
import com.hbm.util.ItemStackUtil;
import com.hbm.util.Tuple.Pair;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

/**
 * One page per ore type, read from top to bottom. Every row is one step: inputs, machines, outputs. The first output is
 * carried over into the next row. Only the best way is drawn, the text below tells what skipping a step costs.
 * Results come from the recipes since the config can change them.
 */
public class BedrockOreProcessingHandler extends NEIDiagramHandler {

	private static final String KEY = "ntmBedrockOreProcessing";
	private static final String LANG = "nei.bedrock_ore_processing.";

	/** The longest page, shorter ones report their own height */
	private static final int HEIGHT = 980;

	// centers of the columns, rows with a single machine have their outputs in place of the second one
	private static final int INPUT = 13, FLUID = 31, MACHINE = 54, SECOND = 76, OUTPUT = 98;
	/** Distance to the next row, with and without an output being carried over */
	private static final int CARRY = 34, BRANCH = 24;

	private static final FluidType[] LEACHING = {Fluids.SULFURIC_ACID, Fluids.SOLVENT, Fluids.RADIOSOLVENT};
	private static final BedrockOreGrade[] LEACHED = {BedrockOreGrade.PRIMARY_SULFURIC, BedrockOreGrade.PRIMARY_SOLVENT, BedrockOreGrade.PRIMARY_RAD};
	private static final BedrockOreGrade[] UNLEACHED = {BedrockOreGrade.PRIMARY, BedrockOreGrade.PRIMARY_NOSULFURIC, BedrockOreGrade.PRIMARY_NOSOLVENT};
	private static final BedrockOreGrade[] BYPRODUCT = {BedrockOreGrade.SULFURIC_BYPRODUCT, BedrockOreGrade.SOLVENT_BYPRODUCT, BedrockOreGrade.RAD_BYPRODUCT};
	private static final BedrockOreGrade[] ROASTED = {BedrockOreGrade.SULFURIC_ROASTED, BedrockOreGrade.SOLVENT_ROASTED, BedrockOreGrade.RAD_ROASTED};
	private static final BedrockOreGrade[] ARC = {BedrockOreGrade.SULFURIC_ARC, BedrockOreGrade.SOLVENT_ARC, BedrockOreGrade.RAD_ARC};
	private static final BedrockOreGrade[] WASHED = {BedrockOreGrade.SULFURIC_WASHED, BedrockOreGrade.SOLVENT_WASHED, BedrockOreGrade.RAD_WASHED};

	public class OreDiagram extends Diagram {

		private final CelestialBedrockOreType type;

		/** Center of the current row */
		private int y;
		private int inputY;
		private int section;

		public OreDiagram(CelestialBedrockOreType type) {
			this.type = type;
			addTitle();
			addWashing();
			addLeaching();
			addPrimary();
			addByproduct(type.byproductAcid, 0);
			addByproduct(type.byproductSolvent, 1);
			addByproduct(type.byproductRad, 2);
			addCrumbs();
			addRoasting();
		}

		private void addTitle() {
			text(I18nUtil.resolveKey("item.bedrock_ore.type." + type.suffix + ".name") + " (" + I18nUtil.resolveKey("body." + type.body.name) + ")", 4, 2);
			BedrockOreOutput[] materials = {type.primary, type.byproductAcid, type.byproductSolvent, type.byproductRad};
			for(int i = 0; i < materials.length; i++) item(new ItemStack(ModItems.bedrock_ore_fragment, 1, materials[i].mat.id), INPUT + i * 18, 23);
			y = 23;
		}

		private void addWashing() {
			ItemStack base = ore(BedrockOreGrade.BASE), washed = ore(BedrockOreGrade.BASE_WASHED);
			section(I18nUtil.resolveKey(LANG + "washing"));
			inputs(new ItemStack(ModItems.bedrock_ore_base, 1, type.body.ordinal()), ItemFluidIcon.make(Fluids.WATER, TileEntityMachineOreSlopper.waterUsedBase));
			process(new ItemStack(ModBlocks.machine_ore_slopper), Arrays.asList(base, ItemFluidIcon.make(Fluids.SLOP, TileEntityMachineOreSlopper.waterUsedBase)));
			carry(SECOND);
			inputs(base, acid(base, Fluids.WATER));
			process(machine(ModBlocks.machine_crystallizer, washed), new ItemStack(ModBlocks.machine_centrifuge), centrifuged(washed));
			note("noWashing", count(centrifuged(base)));
		}

		private void addLeaching() {
			section(I18nUtil.resolveKey(LANG + "leaching"));
			for(int i = 0; i < LEACHING.length; i++) {
				if(i > 0) carry(OUTPUT);
				ItemStack chunk = ore(UNLEACHED[i]), leached = ore(LEACHED[i]);
				inputs(chunk, acid(chunk, LEACHING[i]));
				process(machine(ModBlocks.machine_crystallizer, leached), new ItemStack(ModBlocks.machine_centrifuge), centrifuged(leached));
			}
		}

		private void addPrimary() {
			ItemStack chunk = ore(BedrockOreGrade.PRIMARY_NORAD), first = ore(BedrockOreGrade.PRIMARY_FIRST);
			section(I18nUtil.resolveKey(LANG + "primary", name(type.primary)));
			inputs(chunk, acid(chunk, Fluids.HYDROGEN));
			process(new ItemStack(ModBlocks.machine_crystallizer), Arrays.asList(first));
			carry(SECOND);
			inputs(first, nitricAcid());
			process(new ItemStack(ModBlocks.machine_electrolyser), electrolysed(first));
			showYield(electrolysed(first));
			addSmelting(first);
			branch();
			process(new ItemStack(ModBlocks.machine_centrifuge), centrifuged(first));
			showYield(centrifuged(first));
			note("noHydrogen", amount(centrifuged(chunk)));
		}

		private void addByproduct(BedrockOreOutput material, int i) {
			ItemStack chunk = ore(BYPRODUCT[i]), roasted = ore(ROASTED[i]), arc = ore(ARC[i]), washed = ore(WASHED[i]);
			section(I18nUtil.resolveKey(LANG + "byproduct", name(material)));
			inputs(chunk, null);
			process(oven(roasted), new ItemStack(ModBlocks.machine_arc_furnace), Arrays.asList(arcSolid(roasted), roastingFluid(chunk)));
			carry(OUTPUT);
			inputs(required(arc, Fluids.WATER), acid(arc, Fluids.WATER));
			process(new ItemStack(ModBlocks.machine_crystallizer), Arrays.asList(washed));
			carry(SECOND);

			inputs(washed, null);
			ItemStack molten = arcMolten(washed);
			if(molten != null) {
				process(new ItemStack(ModBlocks.machine_arc_furnace), Arrays.asList(molten));
				showYield(Arrays.asList(molten));
				branch();
			}
			process(new ItemStack(ModBlocks.machine_centrifuge), centrifuged(washed));
			showYield(centrifuged(washed));
			ItemStack unroasted = arcSolid(chunk);
			if(unroasted != null) note("noRoasting", unroasted.stackSize + "x");
			note("noSmelting", "1x");
		}

		private void addCrumbs() {
			ItemStack crumbs = ore(BedrockOreGrade.CRUMBS);
			section(I18nUtil.resolveKey(LANG + "crumbs"));
			inputs(crumbs, nitricAcid());
			process(new ItemStack(ModBlocks.machine_electrolyser), electrolysed(crumbs));
			showYield(electrolysed(crumbs));
			addSmelting(crumbs);
			y += BRANCH;
			inputs(required(ore(BedrockOreGrade.CRUMBS), Fluids.SLOP), acid(crumbs, Fluids.SLOP));
			process(new ItemStack(ModBlocks.machine_crystallizer), Arrays.asList(acidized(crumbs, Fluids.SLOP)));
		}

		/** Roasting the ore itself changes nothing, this is only for the fluid */
		private void addRoasting() {
			ItemStack base = ore(BedrockOreGrade.BASE), primary = ore(BedrockOreGrade.PRIMARY);
			section(I18nUtil.resolveKey(LANG + "roasting"));
			inputs(base, null);
			process(oven(null), Arrays.asList(roasted(base), roastingFluid(base)));
			y += BRANCH;
			inputs(primary, null);
			process(oven(null), Arrays.asList(roasted(primary), roastingFluid(primary)));
		}

		private void addSmelting(ItemStack input) {
			ItemStack molten = arcMolten(input);
			if(molten == null) return;
			branch();
			process(new ItemStack(ModBlocks.machine_arc_furnace), Arrays.asList(molten));
			showYield(Arrays.asList(molten));
		}

		private void section(String title) {
			separator(y + 13);
			text(++section + ". " + title, 4, y + 18);
			y += 40;
		}

		private void inputs(Object input, Object fluid) {
			inputY = y;
			item(input, INPUT, y);
			if(fluid != null) item(fluid, FLUID, y);
			arrow((fluid != null ? FLUID : INPUT) + 9, y, MACHINE - 8, y);
		}

		private void process(Object machine, List<?> outputs) {
			machine(machine, MACHINE, y);
			outputs(SECOND, outputs);
		}

		private void process(Object first, Object second, List<?> outputs) {
			machine(first, MACHINE, y);
			arrow(MACHINE + 8, y, SECOND - 8, y);
			machine(second, SECOND, y);
			outputs(OUTPUT, outputs);
		}

		private void outputs(int x, List<?> outputs) {
			arrow(x - 14, y, x - 9, y);
			for(int i = 0; i < outputs.size(); i++) if(outputs.get(i) != null) item(outputs.get(i), x + i * 18, y);
		}

		/** Leads the first output into the next row */
		private void carry(int from) {
			int middle = y + CARRY / 2 - 1;
			line(from, y + 9, from, middle);
			line(from, middle, INPUT, middle);
			arrow(INPUT, middle, INPUT, y + CARRY - 9);
			y += CARRY;
		}

		/** Another machine for the last input */
		private void branch() {
			line(INPUT, inputY + 9, INPUT, y + BRANCH);
			y += BRANCH;
			arrow(INPUT, y, MACHINE - 8, y);
		}

		private void note(String key, String value) {
			if(value.isEmpty()) return;
			text(I18nUtil.resolveKey(LANG + key, value), 4, y + 13);
			y += 11;
		}

		private void showYield(List<ItemStack> outputs) {
			if(outputs.size() < 3) text(amount(outputs), SECOND + outputs.size() * 18 - 5, y - 4);
		}

		/** The machine with what it makes in its tooltip, for results that go straight into the next machine */
		private ItemStack machine(Block block, ItemStack result) {
			return ItemStackUtil.addTooltipToStack(new ItemStack(block), "-> " + result.getDisplayName());
		}

		/** The pyrolysis oven does the same as the combination oven */
		private ItemStack oven(ItemStack result) {
			String alternative = "/ " + new ItemStack(ModBlocks.machine_pyrooven).getDisplayName();
			ItemStack stack = new ItemStack(ModBlocks.furnace_combination);
			return result != null ? ItemStackUtil.addTooltipToStack(stack, alternative, "-> " + result.getDisplayName()) : ItemStackUtil.addTooltipToStack(stack, alternative);
		}

		private String name(BedrockOreOutput output) {
			return I18nUtil.resolveKey(output.mat.getUnlocalizedName());
		}

		private String count(List<ItemStack> outputs) {
			return outputs.isEmpty() ? "" : outputs.get(0).stackSize + "x";
		}

		/** How much metal the outputs contain, empty for materials without ingots */
		private String amount(List<ItemStack> outputs) {
			int amount = 0;
			for(ItemStack stack : outputs) {
				NTMMaterial material = Mats.matById.get(stack.getItemDamage());
				if(material == null || material == Mats.MAT_SLAG || material.smeltable != SmeltingBehavior.SMELTABLE) continue;
				if(stack.getItem() == ModItems.bedrock_ore_fragment) amount += MaterialShapes.FRAGMENT.q(stack.stackSize);
				if(stack.getItem() == ModItems.scraps) amount += ItemScraps.getMats(stack).amount;
			}
			if(amount == 0) return "";
			double ingots = BobMathUtil.roundDecimal(amount / (double) MaterialShapes.INGOT.q(1), 2);
			return I18nUtil.resolveKey(LANG + (ingots == 1 ? "ingot" : "ingots"), ingots == (int) ingots ? String.valueOf((int) ingots) : String.valueOf(ingots));
		}

		private ItemStack ore(BedrockOreGrade grade) {
			return ItemBedrockOreNew.make(grade, type);
		}

		private ItemStack acidized(ItemStack input, FluidType fluid) {
			CrystallizerRecipe recipe = CrystallizerRecipes.getOutput(input, fluid);
			return recipe != null ? recipe.output : null;
		}

		private ItemStack acid(ItemStack input, FluidType fluid) {
			CrystallizerRecipe recipe = CrystallizerRecipes.getOutput(input, fluid);
			return recipe != null ? ItemFluidIcon.make(fluid, recipe.acidAmount) : null;
		}

		/** The input in the amount that the acidizer needs */
		private ItemStack required(ItemStack input, FluidType fluid) {
			CrystallizerRecipe recipe = CrystallizerRecipes.getOutput(input, fluid);
			if(recipe != null) input.stackSize = recipe.itemAmount;
			return input;
		}

		/** Outputs of the centrifuge, equal ones are merged */
		private List<ItemStack> centrifuged(ItemStack input) {
			List<ItemStack> merged = new ArrayList<>();
			ItemStack[] outputs = CentrifugeRecipes.getOutput(input);
			if(outputs == null) return merged;
			outer: for(ItemStack output : outputs) {
				if(output == null) continue;
				for(ItemStack other : merged) if(other.isItemEqual(output)) {
					other.stackSize += output.stackSize;
					continue outer;
				}
				merged.add(output);
			}
			return merged;
		}

		private ItemStack arcSolid(ItemStack input) {
			ArcFurnaceRecipe recipe = ArcFurnaceRecipes.getOutput(input, false);
			return recipe != null ? recipe.solidOutput : null;
		}

		/** null if the material can't be molten */
		private ItemStack arcMolten(ItemStack input) {
			ArcFurnaceRecipe recipe = ArcFurnaceRecipes.getOutput(input, true);
			return recipe != null && recipe.fluidOutput.length > 0 ? ItemScraps.create(recipe.fluidOutput[0], true) : null;
		}

		private List<ItemStack> electrolysed(ItemStack input) {
			List<ItemStack> outputs = new ArrayList<>();
			ElectrolysisMetalRecipe recipe = ElectrolyserMetalRecipes.getRecipe(input);
			if(recipe == null) return outputs;
			if(recipe.output1 != null) outputs.add(ItemScraps.create(recipe.output1, true));
			if(recipe.output2 != null) outputs.add(ItemScraps.create(recipe.output2, true));
			outputs.addAll(Arrays.asList(recipe.byproduct));
			return outputs;
		}

		private ItemStack roasted(ItemStack input) {
			Pair<ItemStack, FluidStack> recipe = CombinationRecipes.getOutput(input);
			return recipe != null ? recipe.getKey() : null;
		}

		private ItemStack roastingFluid(ItemStack input) {
			Pair<ItemStack, FluidStack> recipe = CombinationRecipes.getOutput(input);
			return recipe != null && recipe.getValue() != null ? ItemFluidIcon.make(recipe.getValue()) : null;
		}

		private ItemStack nitricAcid() {
			return ItemFluidIcon.make(Fluids.NITRIC_ACID, 100);
		}
	}

	private void addType(CelestialBedrockOreType type) {
		this.arecipes.add(new OreDiagram(type));
	}

	@Override
	protected void addAll() {
		for(CelestialBedrockOreType type : CelestialBedrockOre.getAllTypes()) addType(type);
	}

	@Override
	protected void addFor(ItemStack stack, boolean usage) {
		if(stack.getItem() == ModItems.bedrock_ore) {
			addType(((ItemBedrockOreNew) ModItems.bedrock_ore).getType(stack.getItemDamage()));
		} else if(usage && stack.getItem() == ModItems.bedrock_ore_base) {
			CelestialBedrockOre ore = CelestialBedrockOre.get(ItemBedrockOreBase.getOreBody(stack));
			if(ore != null) for(CelestialBedrockOreType type : ore.types) addType(type);
		} else if(!usage && stack.getItem() == ModItems.bedrock_ore_fragment) {
			int material = stack.getItemDamage();
			for(CelestialBedrockOreType type : CelestialBedrockOre.getAllTypes()) {
				if(isMaterial(type.primary, material) || isMaterial(type.byproductAcid, material) || isMaterial(type.byproductSolvent, material) || isMaterial(type.byproductRad, material)) addType(type);
			}
		}
	}

	private static boolean isMaterial(BedrockOreOutput output, int material) {
		return output != null && output.mat.id == material;
	}

	@Override
	public void loadTransferRects() {
		transferRects.add(new RecipeTransferRect(new Rectangle(2, 0, 120, 12), KEY));
	}

	@Override public String getRecipeName() { return I18nUtil.resolveKey("nei.bedrock_ore_processing.name"); }
	@Override public ItemStack[] getMachinesForRecipe() { return new ItemStack[] {new ItemStack(ModBlocks.machine_ore_slopper)}; }
	@Override public String getRecipeID() { return KEY; }
	@Override public int getRecipeHeight() { return HEIGHT; }
	@Override public int getRecipeHeight(int recipe) { return ((OreDiagram) this.arecipes.get(recipe)).y + 17; }
}
