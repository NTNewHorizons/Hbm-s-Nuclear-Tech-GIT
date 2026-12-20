package com.hbm.inventory.recipes;

import static com.hbm.inventory.OreDictManager.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.hbm.blocks.ModBlocks;
import com.hbm.config.GeneralConfig;
import com.hbm.inventory.FluidStack;
import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.RecipesCommon.ComparableStack;
import com.hbm.inventory.RecipesCommon.OreDictStack;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.recipes.loader.GenericRecipe;
import com.hbm.inventory.recipes.loader.GenericRecipes;
import com.hbm.inventory.recipes.loader.GenericRecipes.ChanceOutput;
import com.hbm.items.ItemEnums.EnumExpensiveType;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.items.machine.ItemDrive.EnumDriveType;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.util.ChipQuality;
import com.hbm.util.Tuple.Pair;
import com.hbm.inventory.recipes.LithoRecipeParts.DisplayOutput;
import com.hbm.inventory.recipes.LithoRecipeParts.DynamicRecipe;
import com.hbm.inventory.recipes.LithoRecipeParts.MetaStack;
import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;
import java.util.function.Function;
import com.hbm.items.machine.ItemFluidIcon;

import net.minecraft.item.ItemStack;

/**
 * Photolithography: crystal kinds and every recipe of the chain.
 * <pre>
 * bare wafer (assembler) -> [coat (chem plant) -> expose (lithograph) -> etch (chem plant)] x layers
 *   -> dicing (assembler) -> crystals {kind, quality} -> packaging (assembler) -> chip {quality}
 * </pre>
 * The dice are rolled once, on the last exposure. All other steps are deterministic.
 */
public class LithographyRecipes {

	public static enum CrystalKind {
		//		wavelength				layers	528	ticks	HE/t		perf	dmg		dies	color		etchant
		LOGIC(	EnumWavelengths.IR,			2,	3,	133,	2_000L,		8,		15,		4,	0x5FA8E0),
		BISMUTH(EnumWavelengths.VISIBLE,	3,	4,	200,	10_000L,	5,		20,		4,	0xB070C8),
		QUANTUM(EnumWavelengths.UV,			4,	6,	267,	50_000L,	3,		25,		2,	0x40E0D8),
		GAAS(	EnumWavelengths.XRAY,		3,	5,	200,	25_000L,	4,		22,		4,	0xA8A060),
		DENSE(	EnumWavelengths.GAMMA,		5,	8,	333,	150_000L,	2,		30,		2,	0xE8C050),
		DIGAMMA(EnumWavelengths.DRX,		1,	1,	400,	500_000L,	0,		30,		2,	0xA01010);

		public final EnumWavelengths wavelength;
		private final int layers;
		private final int layers528;
		/** Exposure time per layer in ticks, with water cooling and no upgrades */
		public final int duration;
		/** Lithograph consumption in HE/t. The FEL needs its own power on top. */
		public final long power;
		/** Base perfect chance in percent (digamma: this is unused, cursed takes the rest) */
		public final int basePerfect;
		/** Base damaged chance in percent */
		public final int baseDamaged;
		/** Crystals per imprecise or damaged wafer, perfect wafers give twice as many */
		public final int dies;
		public final int color;

		CrystalKind(EnumWavelengths wavelength, int layers, int layers528, int duration, long power, int basePerfect, int baseDamaged, int dies, int color) {
			this.wavelength = wavelength;
			this.layers = layers;
			this.layers528 = layers528;
			this.duration = duration;
			this.power = power;
			this.basePerfect = basePerfect;
			this.baseDamaged = baseDamaged;
			this.dies = dies;
			this.color = color;
		}

		public int getLayers() {
			return GeneralConfig.enable528 ? layers528 : layers;
		}

		/** 528 mode requires ion implantation in the cyclotron for bismuth crystals and up. */
		public boolean needsImplantation() {
			return GeneralConfig.enable528 && this != LOGIC && this != DIGAMMA;
		}

		public boolean isCursed() {
			return this == DIGAMMA;
		}

		public FluidType getEtchant() {
			switch(this) {
			case LOGIC: return Fluids.SULFURIC_ACID;
			case BISMUTH:
			case QUANTUM: return Fluids.NITRIC_ACID;
			case GAAS:
			case DENSE: return Fluids.PEROXIDE;
			default: return Fluids.RADIOSOLVENT;
			}
		}

		/** The chip a crystal of this kind is packaged into. GaAs also makes hafnium and molybdenum chips. */
		public EnumCircuitType getChip() {
			switch(this) {
			case LOGIC: return EnumCircuitType.CHIP_LOGIC;
			case BISMUTH: return EnumCircuitType.CHIP_BISMOID;
			case QUANTUM: return EnumCircuitType.CHIP_QUANTUM;
			case GAAS: return EnumCircuitType.GASCHIP;
			case DENSE: return EnumCircuitType.CHIP_DENSE;
			default: return EnumCircuitType.CHIP_DIGAMMA;
			}
		}

		public String getUnlocalized() {
			return "lithography.kind." + this.name().toLowerCase(Locale.US);
		}

		/** The kind a damaged finished wafer can be downgraded to (used as an imprecise wafer of that kind), null for none */
		public CrystalKind getLowerKind() {
			switch(this) {
			case BISMUTH: return LOGIC;
			case QUANTUM: return BISMUTH;
			case GAAS: return LOGIC;
			case DENSE: return QUANTUM;
			default: return null;
			}
		}

		public static CrystalKind byOrdinal(int i) {
			CrystalKind[] all = values();
			return i >= 0 && i < all.length ? all[i] : LOGIC;
		}
	}

	/** Coolants of the lithograph, the same trade-off as the supercomputer: faster coolant, more defects. */
	public static enum Coolant {
		WATER(1.0D, 0, 0),
		PFM(0.5D, 0, 5),
		HELIUM(0.2D, -1, 12);

		/** Exposure time multiplier */
		public final double timeMult;
		/** Added to the perfect chance (percentage points) */
		public final int perfectBonus;
		/** Added to the damaged chance (percentage points) */
		public final int damagedBonus;

		Coolant(double timeMult, int perfectBonus, int damagedBonus) {
			this.timeMult = timeMult;
			this.perfectBonus = perfectBonus;
			this.damagedBonus = damagedBonus;
		}

		public FluidType getInput() {
			switch(this) {
			case WATER: return Fluids.WATER;
			case PFM: return Fluids.PERFLUOROMETHYL_COLD;
			default: return Fluids.HELIUM4;
			}
		}

		/** Heated coolant leaving the machine, null for helium (vented) */
		public FluidType getOutput() {
			switch(this) {
			case WATER: return Fluids.SPENTSTEAM;
			case PFM: return Fluids.PERFLUOROMETHYL;
			default: return null;
			}
		}

		public static Coolant fromFluid(FluidType type) {
			for(Coolant c : values()) if(c.getInput() == type) return c;
			return null;
		}
	}

	/** Coolant per exposure in mB */
	public static final int COOLANT_PER_EXPOSURE = 1_000;
	public static final int PHOTORESIST_PER_COAT = 250;
	public static final int SOLVENT_PER_ETCH = 250;
	public static final int ETCHANT_PER_ETCH = 500;

	public static final String GROUP_COAT = "autoswitch.lithoCoat";
	public static final String GROUP_ETCH = "autoswitch.lithoEtch";
	public static final String GROUP_STRIP = "autoswitch.lithoStrip";
	public static final String GROUP_DICE = "autoswitch.lithoDice";
	public static final String GROUP_PACKAGE = "autoswitch.lithoPackage";
	public static final String GROUP_DOWNGRADE = "autoswitch.lithoDowngrade";

	/*
	 * Chemical plant: photoresist (in the recipe file). Coating, etching and stripping are unified recipes, see registerChemicalPlantPost.
	 */
	public static void registerChemicalPlant(ChemicalPlantRecipes set) {

		set.register(new GenericRecipe("chem.photoresist").setupNamed(100, 1_000).setIcon(ModItems.fluid_icon, Fluids.PHOTORESIST.getID())
				.inputItems(new OreDictStack(ANY_PLASTIC.ingot(), 1))
				.inputFluids(new FluidStack(Fluids.SOLVENT, 500))
				.outputFluids(new FluidStack(Fluids.PHOTORESIST, 1_000)));
	}

	public static final String GROUP_CHEM = "autoswitch.lithoChem";
	public static final String GROUP_ASS = "autoswitch.lithoAss";

	public static int waferMaxMeta() { return CrystalKind.values().length * 16 * 4 * ChipQuality.values().length - 1; }
	public static int crystalMaxMeta() { return CrystalKind.values().length * ChipQuality.values().length - 1; }

	private static boolean isFinal(CrystalKind kind, ChipQuality q) {
		for(ChipQuality f : finalQualities(kind)) if(f == q) return true;
		return false;
	}

	/** Clean wafer with layers still to go (528: the first coat needs an implanted wafer) */
	public static boolean isCoatable(int meta) {
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		int layers = ItemLithoWafer.getLayers(meta);
		int phase = ItemLithoWafer.getPhase(meta);
		if(ItemLithoWafer.getQuality(meta) != ChipQuality.NONE || layers >= kind.getLayers()) return false;
		boolean implant = layers == 0 && kind.needsImplantation();
		return implant ? phase == ItemLithoWafer.PHASE_IMPLANTED : phase == ItemLithoWafer.PHASE_CLEAN;
	}

	/** Exposed wafer of this kind: an intermediate layer, or the last one with its rolled quality */
	public static boolean isEtchable(CrystalKind kind, int meta) {
		if(ItemLithoWafer.getKind(meta) != kind || ItemLithoWafer.getPhase(meta) != ItemLithoWafer.PHASE_EXPOSED) return false;
		int layers = ItemLithoWafer.getLayers(meta);
		ChipQuality q = ItemLithoWafer.getQuality(meta);
		if(layers >= 1 && layers < kind.getLayers()) return q == ChipQuality.NONE;
		return layers == kind.getLayers() && isFinal(kind, q);
	}

	/** Scrap from a ruined exposure (exposed, layers short of the total) or a finished damaged wafer (etched) */
	public static boolean isStrippable(int meta) {
		if(ItemLithoWafer.getQuality(meta) != ChipQuality.DAMAGED) return false;
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		int layers = ItemLithoWafer.getLayers(meta);
		int phase = ItemLithoWafer.getPhase(meta);
		return (phase == ItemLithoWafer.PHASE_EXPOSED && layers < kind.getLayers()) || (phase == ItemLithoWafer.PHASE_CLEAN && layers == kind.getLayers());
	}

	/** Finished (all layers, etched) wafer */
	public static boolean isDiceable(int meta) {
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		return ItemLithoWafer.getPhase(meta) == ItemLithoWafer.PHASE_CLEAN && ItemLithoWafer.getLayers(meta) == kind.getLayers() && isFinal(kind, ItemLithoWafer.getQuality(meta));
	}

	public static boolean isPackageable(int meta) {
		return isFinal(crystalKind(meta), crystalQuality(meta));
	}

	private static List<ItemStack> possibilities(AStack in, Function<ItemStack, IOutput[]> f) {
		List<ItemStack> list = new ArrayList<>();
		for(ItemStack stack : in.extractForNEI()) {
			IOutput[] out = f.apply(stack);
			if(out == null) continue;
			for(ItemStack o : out[0].getAllPossibilities()) {
				boolean dupe = false;
				for(ItemStack l : list) if(l.getItem() == o.getItem() && l.getItemDamage() == o.getItemDamage() && ItemStack.areItemStackTagsEqual(l, o)) dupe = true;
				if(!dupe) list.add(o);
			}
		}
		return list;
	}

	/** A unified recipe whose output only depends on the first input */
	private static DynamicRecipe dynamic(String name, String label, MetaStack in, Function<ItemStack, IOutput[]> f, ItemStack icon) {
		DynamicRecipe recipe = new DynamicRecipe(name, inputs -> f.apply(inputs[0]));
		recipe.setNamed().setIcon(icon);
		recipe.inputItem = new AStack[] {in};
		recipe.outputItems(new DisplayOutput(label, possibilities(in, f)));
		return recipe;
	}

	/**
	 * Unified chemical plant recipes, registered after the recipe file: one coating recipe for every wafer, one etching
	 * recipe per etchant kind, one stripping recipe. They auto-switch between each other by the wafer put in.
	 */
	public static void registerChemicalPlantPost(ChemicalPlantRecipes set) {

		MetaStack coatIn = new MetaStack(ModItems.litho_wafer, 1, waferMaxMeta(), LithographyRecipes::isCoatable);
		DynamicRecipe coat = dynamic("chem.lithoCoat", "lithography.recipe.coat.rule", coatIn,
				s -> LithoRecipeParts.single(ItemLithoWafer.make(ItemLithoWafer.getKind(s), ItemLithoWafer.getLayers(s), ItemLithoWafer.PHASE_COATED, ChipQuality.NONE)),
				ItemLithoWafer.make(CrystalKind.LOGIC, 0, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE));
		coat.setup(60, 500).inputFluids(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT)).inputFluidsEx(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT * 2));
		coat.setGroup(GROUP_CHEM, set);
		set.register(coat);

		// etching: one recipe per etchant, every kind that uses it
		List<FluidType> etchants = new ArrayList<>();
		for(CrystalKind kind : CrystalKind.values()) if(!etchants.contains(kind.getEtchant())) etchants.add(kind.getEtchant());
		for(FluidType etchant : etchants) {
			MetaStack etchIn = new MetaStack(ModItems.litho_wafer, 1, waferMaxMeta(), meta -> ItemLithoWafer.getKind(meta).getEtchant() == etchant && isEtchable(ItemLithoWafer.getKind(meta), meta));
			CrystalKind first = null;
			for(CrystalKind kind : CrystalKind.values()) if(first == null && kind.getEtchant() == etchant) first = kind;
			DynamicRecipe etch = dynamic("chem.lithoEtch." + etchant.getName().toLowerCase(Locale.US), "lithography.recipe.etch.rule", etchIn,
					s -> LithoRecipeParts.single(ItemLithoWafer.make(ItemLithoWafer.getKind(s), ItemLithoWafer.getLayers(s), ItemLithoWafer.PHASE_CLEAN, ItemLithoWafer.getQuality(s))),
					ItemLithoWafer.make(first, first.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE));
			etch.setup(80, 1_000)
					.inputFluids(new FluidStack(Fluids.SOLVENT, SOLVENT_PER_ETCH), new FluidStack(etchant, ETCHANT_PER_ETCH))
					.inputFluidsEx(new FluidStack(Fluids.SOLVENT, SOLVENT_PER_ETCH * 2), new FluidStack(etchant, ETCHANT_PER_ETCH * 2));
			etch.setGroup(GROUP_CHEM, set);
			set.register(etch);
		}

		// stripping: a damaged wafer goes back to a bare wafer, part of the substrate is lost
		MetaStack stripIn = new MetaStack(ModItems.litho_wafer, 1, waferMaxMeta(), LithographyRecipes::isStrippable);
		DynamicRecipe strip = dynamic("chem.lithoStrip", "lithography.recipe.strip.rule", stripIn,
				s -> new IOutput[] {new ChanceOutput(ItemLithoWafer.make(ItemLithoWafer.getKind(s), 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE), 0.75F)},
				ItemLithoWafer.make(CrystalKind.LOGIC, 0, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED));
		strip.setup(100, 500).inputFluids(new FluidStack(Fluids.SOLVENT, 1_000));
		strip.setGroup(GROUP_CHEM, set);
		set.register(strip);
	}

	/** {layers, phase} of every damaged wafer state: finished (clean or exposed) and scrap at any layer (exposed) */
	public static List<int[]> stripInputs(CrystalKind kind) {
		List<int[]> list = new ArrayList<>();
		int layers = kind.getLayers();
		list.add(new int[] {layers, ItemLithoWafer.PHASE_CLEAN});
		for(int l = 0; l <= layers; l++) list.add(new int[] {l, ItemLithoWafer.PHASE_EXPOSED});
		return list;
	}

	public static ChipQuality[] finalQualities(CrystalKind kind) {
		if(kind.isCursed()) return new ChipQuality[] {ChipQuality.CURSED, ChipQuality.DAMAGED};
		return new ChipQuality[] {ChipQuality.PERFECT, ChipQuality.IMPRECISE, ChipQuality.DAMAGED};
	}

	/*
	 * Assembly machine: bare wafers, photomasks and downgrades (in the recipe file); dicing and packaging are unified
	 * recipes, see registerAssemblerPost
	 */
	public static void registerAssembler(AssemblyMachineRecipes set) {

		// ME Data Bridge, tier 1-3 (needs AE2 processors)
		if(cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2")) {
			net.minecraft.item.Item ae = cpw.mods.fml.common.registry.GameRegistry.findItem("appliedenergistics2", "item.ItemMultiMaterial");
			if(ae != null) {
				set.register(new GenericRecipe("ass.meBridge1").setup(400, 2_000)
						.inputItems(new OreDictStack(STEEL.plate(), 8), new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_LOGIC), new ComparableStack(ae, 2, 22), new ComparableStack(ae, 2, 23), new ComparableStack(ae, 2, 24), new OreDictStack(GOLD.wireFine(), 16))
						.outputItems(new ItemStack(ModBlocks.machine_me_bridge, 1, 0)));
				set.register(new GenericRecipe("ass.meBridge2").setup(600, 10_000)
						.inputItems(new ComparableStack(ModBlocks.machine_me_bridge, 1, 0), new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_BISMOID), new ComparableStack(ae, 4, 22), new ComparableStack(ae, 4, 23), new ComparableStack(ae, 4, 24))
						.outputItems(new ItemStack(ModBlocks.machine_me_bridge, 1, 1)));
				set.register(new GenericRecipe("ass.meBridge3").setup(800, 50_000)
						.inputItems(new ComparableStack(ModBlocks.machine_me_bridge, 1, 1), new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_QUANTUM), new ComparableStack(ae, 8, 22), new ComparableStack(ae, 8, 23), new ComparableStack(ae, 8, 24))
						.outputItems(new ItemStack(ModBlocks.machine_me_bridge, 1, 2)));
			}
		}

		// bare wafers (substrates)
		bareWafer(set, CrystalKind.LOGIC, 100, 500, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.SILICON));
		bareWafer(set, CrystalKind.BISMUTH, 150, 1_000, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.SILICON), new OreDictStack(ANY_BISMOID.nugget(), 1));
		bareWafer(set, CrystalKind.QUANTUM, 200, 5_000, new FluidStack(Fluids.PEROXIDE, 250),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(BSCCO.wireDense(), 1), new ComparableStack(ModItems.pellet_charged, 1));
		bareWafer(set, CrystalKind.GAAS, 150, 2_000, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.GAAS));
		bareWafer(set, CrystalKind.DENSE, 300, 20_000, new FluidStack(Fluids.PEROXIDE, 500),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(OSMIRIDIUM.nugget(), 1));
		bareWafer(set, CrystalKind.DIGAMMA, 300, 50_000, new FluidStack(Fluids.PEROXIDE, 500),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(DNT.nugget(), 1));

		// photomasks, 528 makes them in the precision assembler instead
		if(!GeneralConfig.enable528) {
			mask(set, CrystalKind.LOGIC, new ComparableStack(ModItems.circuit, 2, EnumCircuitType.ADVANCED));
			mask(set, CrystalKind.BISMUTH, new ComparableStack(ModItems.circuit, 4, EnumCircuitType.CHIP_LOGIC));
			mask(set, CrystalKind.QUANTUM, new ComparableStack(ModItems.circuit, 4, EnumCircuitType.CHIP_BISMOID));
			mask(set, CrystalKind.GAAS, new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_LOGIC));
			mask(set, CrystalKind.DENSE, new ComparableStack(ModItems.circuit, 4, EnumCircuitType.CHIP_QUANTUM));
			mask(set, CrystalKind.DIGAMMA, new ComparableStack(ModItems.circuit, 4, EnumCircuitType.CHIP_DENSE));
		}

	}

	/** Chip of a packaged crystal: damaged crystals make damaged chips, cursed ones the (untagged) digamma chip */
	public static ItemStack packagedChip(EnumCircuitType chip, ChipQuality q) {
		if(q == ChipQuality.DAMAGED) return new ItemStack(ModItems.circuit_damaged, 1, chip.ordinal());
		return ChipQuality.apply(new ItemStack(ModItems.circuit, 1, chip.ordinal()), q == ChipQuality.CURSED ? ChipQuality.NONE : q);
	}

	/**
	 * Unified assembler recipes, registered after the recipe file: one dicing recipe for every finished wafer, one
	 * packaging recipe for every crystal (plus the hafnium and molybdenum variants of GaAs, picked by hand).
	 */
	public static void registerAssemblerPost(AssemblyMachineRecipes set) {

		MetaStack diceIn = new MetaStack(ModItems.litho_wafer, 1, waferMaxMeta(), LithographyRecipes::isDiceable);
		DynamicRecipe dice = dynamic("ass.lithoDice", "lithography.recipe.dice.rule", diceIn, s -> {
			CrystalKind kind = ItemLithoWafer.getKind(s);
			ChipQuality q = ItemLithoWafer.getQuality(s);
			return LithoRecipeParts.single(new ItemStack(ModItems.litho_crystal, q == ChipQuality.PERFECT ? kind.dies * 2 : kind.dies, encodeCrystal(kind, q)));
		}, new ItemStack(ModItems.litho_crystal, 1, encodeCrystal(CrystalKind.LOGIC, ChipQuality.IMPRECISE)));
		dice.setup(100, 500).inputFluids(new FluidStack(Fluids.WATER, 1_000));
		dice.setGroup(GROUP_ASS, set);
		set.register(dice);

		MetaStack crystal = new MetaStack(ModItems.litho_crystal, 1, crystalMaxMeta(), LithographyRecipes::isPackageable);
		DynamicRecipe pack = dynamic("ass.lithoPackage", "lithography.recipe.package.rule", crystal,
				s -> LithoRecipeParts.single(packagedChip(crystalKind(s.getItemDamage()).getChip(), crystalQuality(s.getItemDamage()))),
				new ItemStack(ModItems.circuit, 1, EnumCircuitType.CHIP_LOGIC.ordinal()));
		pack.setup(60, 250);
		pack.inputItem = new AStack[] {crystal, new ComparableStack(ModItems.plate_polymer, 1), new OreDictStack(GOLD.wireFine(), 2)};
		pack.setGroup(GROUP_ASS, set);
		set.register(pack);

		// hafnium / molybdenum chips share the GaAs crystal with the plain chip: picked by hand, no auto-switch (it would flip forever)
		packageVariant(set, "hf", EnumCircuitType.HFCHIP, new ComparableStack(ModItems.nugget_hafnium));
		packageVariant(set, "mo", EnumCircuitType.MOLYCHIP, new ComparableStack(ModItems.powder_molysite));

		// downgrade: a damaged finished wafer is re-patterned with the mask of the kind below (the mask is not used up)
		// and becomes an imprecise finished wafer of that kind. Picked by hand: dicing takes the same wafer.
		MetaStack damaged = new MetaStack(ModItems.litho_wafer, 1, waferMaxMeta(), meta -> {
			CrystalKind kind = ItemLithoWafer.getKind(meta);
			return kind.getLowerKind() != null && ItemLithoWafer.getPhase(meta) == ItemLithoWafer.PHASE_CLEAN && ItemLithoWafer.getLayers(meta) == kind.getLayers() && ItemLithoWafer.getQuality(meta) == ChipQuality.DAMAGED;
		});
		MetaStack lowerMask = new MetaStack(ModItems.photomask, 0, CrystalKind.values().length - 1, meta -> {
			for(CrystalKind kind : CrystalKind.values()) if(kind.getLowerKind() != null && kind.getLowerKind().ordinal() == meta) return true;
			return false;
		});
		DynamicRecipe downgrade = new DynamicRecipe("ass.lithoDowngrade", inputs -> {
			CrystalKind lower = ItemLithoWafer.getKind(inputs[0]).getLowerKind();
			if(lower == null || inputs[1].getItemDamage() != lower.ordinal()) return null;
			return LithoRecipeParts.single(ItemLithoWafer.make(lower, lower.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE));
		});
		downgrade.setNamed().setIcon(ItemLithoWafer.make(CrystalKind.LOGIC, CrystalKind.LOGIC.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE));
		downgrade.inputItem = new AStack[] {damaged, lowerMask};
		downgrade.outputItems(new DisplayOutput("lithography.recipe.downgrade.rule", possibilities(damaged, s -> {
			CrystalKind lower = ItemLithoWafer.getKind(s).getLowerKind();
			return LithoRecipeParts.single(ItemLithoWafer.make(lower, lower.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE));
		})));
		downgrade.setup(200, 1_000).inputFluids(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT));
		set.register(downgrade);
	}

	private static void packageVariant(AssemblyMachineRecipes set, String suffix, EnumCircuitType chip, AStack extra) {
		MetaStack gaas = new MetaStack(ModItems.litho_crystal, 1, crystalMaxMeta(), meta -> crystalKind(meta) == CrystalKind.GAAS && isPackageable(meta));
		DynamicRecipe recipe = dynamic("ass.lithoPackage." + suffix, "lithography.recipe.package.rule", gaas,
				s -> LithoRecipeParts.single(packagedChip(chip, crystalQuality(s.getItemDamage()))),
				new ItemStack(ModItems.circuit, 1, chip.ordinal()));
		recipe.setup(60, 250);
		recipe.inputItem = new AStack[] {gaas, new ComparableStack(ModItems.plate_polymer, 1), new OreDictStack(GOLD.wireFine(), 2), extra};
		set.register(recipe);
	}

	private static void bareWafer(AssemblyMachineRecipes set, CrystalKind kind, int duration, long power, FluidStack fluid, AStack... inputs) {
		set.register(new GenericRecipe("ass.lithoWafer." + kind.name().toLowerCase(Locale.US)).setup(duration, power)
				.inputItems(inputs)
				.inputFluids(fluid)
				.outputItems(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE)));
	}

	private static void mask(AssemblyMachineRecipes set, CrystalKind kind, AStack pattern) {
		set.register(new GenericRecipe("ass.photomask." + kind.name().toLowerCase(Locale.US)).setup(400, 2_000)
				.inputItems(new ComparableStack(ModBlocks.glass_quartz, 4), new OreDictStack(TA.nugget(), 4), new ComparableStack(ModItems.plate_polymer, 2), pattern)
				.inputItemsEx(new ComparableStack(ModBlocks.glass_quartz, 8), new OreDictStack(TA.nugget(), 8), new ComparableStack(ModItems.item_expensive, 1, EnumExpensiveType.CIRCUIT), pattern)
				.outputItems(new ItemStack(ModItems.photomask, 1, kind.ordinal())));
	}

	/*
	 * Precision assembler (528): photomasks with a success chance, quantum masks need particle simulation data
	 */
	public static void registerPrecAss(PrecAssRecipes set) {
		if(!GeneralConfig.enable528) return;
		precMask(set, CrystalKind.LOGIC, 75, null, new ComparableStack(ModItems.circuit, 2, EnumCircuitType.ADVANCED));
		precMask(set, CrystalKind.BISMUTH, 60, GenericRecipes.POOL_PREFIX_528 + "chip_bismoid", new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_LOGIC));
		precMask(set, CrystalKind.QUANTUM, 40, GenericRecipes.POOL_PREFIX_528 + "chip_quantum", new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_BISMOID), new ComparableStack(ModItems.drive, 1, EnumDriveType.FLASH_PARTICLESIM));
		precMask(set, CrystalKind.GAAS, 50, null, new ComparableStack(ModItems.circuit, 16, EnumCircuitType.CHIP_LOGIC));
		precMask(set, CrystalKind.DENSE, 30, null, new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_QUANTUM), new ComparableStack(ModItems.drive, 1, EnumDriveType.FLASH_PARTICLESIM));
		precMask(set, CrystalKind.DIGAMMA, 25, null, new ComparableStack(ModItems.circuit, 8, EnumCircuitType.CHIP_DENSE));
	}

	/** pool: the 528 blueprint the mask needs (the old 528 chip blueprints keep their meaning), null for none */
	private static void precMask(PrecAssRecipes set, CrystalKind kind, int chance, String pool, AStack... pattern) {
		List<AStack> in = new ArrayList<>();
		in.add(new ComparableStack(ModBlocks.glass_quartz, 8));
		in.add(new OreDictStack(TA.nugget(), 8));
		in.add(new ComparableStack(ModItems.plate_polymer, 4));
		for(AStack a : pattern) in.add(a);
		List<AStack> inEx = new ArrayList<>(in);
		inEx.add(new ComparableStack(ModItems.item_expensive, 2, EnumExpensiveType.CIRCUIT));
		GenericRecipe recipe = new GenericRecipe("precass.photomask." + kind.name().toLowerCase(Locale.US)).setup(600, 5_000L)
				.inputItems(in.toArray(new AStack[0]))
				.inputItemsEx(inEx.toArray(new AStack[0]));
		if(pool != null) recipe.setPools528(pool);
		set.registerPair(recipe,
				new ItemStack(ModItems.photomask, 1, kind.ordinal()), chance, GeneralConfig.enableExpensiveMode ? chance / 2 : chance);
	}

	/*
	 * Cyclotron (528): ion implantation of bare wafers. Bombarding the substrate with ions is what doping is.
	 */
	public static void registerCyclotron(CyclotronRecipes set) {
		if(!GeneralConfig.enable528) return;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.needsImplantation()) continue;
			ComparableStack box = new ComparableStack(kind.ordinal() >= CrystalKind.QUANTUM.ordinal() && kind != CrystalKind.GAAS ? ModItems.part_carbon : ModItems.part_beryllium);
			set.addImplantation(box, new ComparableStack(ModItems.litho_wafer, 1, ItemLithoWafer.encode(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE)),
					ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_IMPLANTED, ChipQuality.NONE), 5);
		}
	}

	/*
	 * Shredder: recycling of damaged wafers, crystals and chips. Defects are material for the next try, not a dead end.
	 */
	public static void registerShredder() {
		for(CrystalKind kind : CrystalKind.values()) {
			for(int[] state : stripInputs(kind)) {
				ShredderRecipes.setRecipe(new ComparableStack(ModItems.litho_wafer, 1, ItemLithoWafer.encode(kind, state[0], state[1], ChipQuality.DAMAGED)), new ItemStack(ModItems.nugget_silicon, 4));
			}
			ShredderRecipes.setRecipe(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.DAMAGED)), new ItemStack(ModItems.nugget_silicon, 1));
		}
		for(EnumCircuitType type : EnumCircuitType.values()) {
			if(ChipQuality.isChip(type.ordinal())) ShredderRecipes.setRecipe(new ComparableStack(ModItems.circuit_damaged, 1, type.ordinal()), new ItemStack(ModItems.nugget_silicon, 1));
		}
	}

	/*
	 * Centrifuge: full recycling of damaged crystals and chips, silicon plus the gold of the bond wires and the
	 * dopant of the substrate (bismuth for bismuth and quantum crystals).
	 */
	public static void registerCentrifuge() {
		for(CrystalKind kind : CrystalKind.values()) {
			ItemStack[] out = recycleOutputs(kind);
			CentrifugeRecipes.recipes.put(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.DAMAGED)), out);
		}
		for(EnumCircuitType type : EnumCircuitType.values()) {
			if(!ChipQuality.isChip(type.ordinal()) || type == EnumCircuitType.CHIP) continue;
			CrystalKind kind = kindOfChip(type);
			ItemStack[] base = recycleOutputs(kind);
			ItemStack[] out = new ItemStack[] {base[0], new ItemStack(net.minecraft.init.Items.gold_nugget, 1), base[2], new ItemStack(ModItems.powder_polymer, 1)};
			CentrifugeRecipes.recipes.put(new ComparableStack(ModItems.circuit_damaged, 1, type.ordinal()), out);
		}
	}

	private static ItemStack[] recycleOutputs(CrystalKind kind) {
		ItemStack dopant;
		switch(kind) {
		case BISMUTH:
		case QUANTUM: dopant = new ItemStack(ModItems.nugget_bismuth, 1); break;
		case GAAS: dopant = new ItemStack(ModItems.nugget_gaas, 1); break;
		case DENSE: dopant = new ItemStack(ModItems.nugget_silicon, 1); break;
		default: dopant = new ItemStack(ModItems.nugget_silicon, 1);
		}
		return new ItemStack[] {new ItemStack(ModItems.nugget_silicon, 2), new ItemStack(net.minecraft.init.Items.gold_nugget, 1), dopant, new ItemStack(ModItems.nugget_silicon, 1)};
	}

	public static CrystalKind kindOfChip(EnumCircuitType type) {
		switch(type) {
		case CHIP_BISMOID: return CrystalKind.BISMUTH;
		case CHIP_QUANTUM: return CrystalKind.QUANTUM;
		case GASCHIP:
		case HFCHIP:
		case MOLYCHIP: return CrystalKind.GAAS;
		case CHIP_DENSE: return CrystalKind.DENSE;
		case CHIP_DIGAMMA: return CrystalKind.DIGAMMA;
		default: return CrystalKind.LOGIC;
		}
	}

	/** The FEL laser crystal a kind needs, for NEI */
	public static ItemStack getLaserCrystal(CrystalKind kind) {
		switch(kind) {
		case LOGIC: return new ItemStack(ModItems.laser_crystal_co2);
		case BISMUTH: return new ItemStack(ModItems.laser_crystal_bismuth);
		case QUANTUM: return new ItemStack(ModItems.laser_crystal_cmb);
		case GAAS: return new ItemStack(ModItems.laser_crystal_iron);
		case DENSE: return new ItemStack(ModItems.laser_crystal_dnt);
		default: return new ItemStack(ModItems.laser_crystal_digamma);
		}
	}

	/** Exposure recipes for NEI, one per kind: coated wafer (any layer) + photomask + FEL crystal -> exposed wafer (all qualities on the last layer) */
	public static List<Pair<Object, Object>> getExposureRecipes() {
		List<Pair<Object, Object>> list = new ArrayList<>();
		for(CrystalKind kind : CrystalKind.values()) {
			if(isHiddenFromNEI(new ItemStack(ModItems.photomask, 1, kind.ordinal()))) continue;
			int layers = kind.getLayers();
			List<ItemStack> wafers = new ArrayList<>();
			List<ItemStack> outs = new ArrayList<>();
			for(int layer = 0; layer < layers; layer++) {
				wafers.add(ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE));
				if(layer + 1 < layers) outs.add(ItemLithoWafer.make(kind, layer + 1, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.NONE));
			}
			for(ChipQuality q : finalQualities(kind)) outs.add(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, q));
			Object[] in = new Object[] {
					wafers.toArray(new ItemStack[0]),
					new ItemStack(ModItems.photomask, 1, kind.ordinal()),
					getLaserCrystal(kind),
					new ItemStack[] {ItemFluidIcon.make(Fluids.WATER, COOLANT_PER_EXPOSURE), ItemFluidIcon.make(Fluids.PERFLUOROMETHYL_COLD, COOLANT_PER_EXPOSURE), ItemFluidIcon.make(Fluids.HELIUM4, COOLANT_PER_EXPOSURE)}
			};
			list.add(new Pair<Object, Object>(in, outs.toArray(new ItemStack[0])));
		}
		return list;
	}

	/**
	 * The digamma (cursed) branch is a secret: its wafers, crystals, masks and chips and every recipe that uses them
	 * stay out of NEI. The recipes still work.
	 */
	public static boolean isHiddenFromNEI(ItemStack stack) {
		if(stack == null || stack.getItem() == null) return false;
		int meta = stack.getItemDamage();
		if(stack.getItem() == ModItems.litho_wafer) return ItemLithoWafer.getKind(meta) == CrystalKind.DIGAMMA;
		if(stack.getItem() == ModItems.litho_crystal) return crystalKind(meta) == CrystalKind.DIGAMMA;
		if(stack.getItem() == ModItems.photomask) return meta == CrystalKind.DIGAMMA.ordinal();
		if(stack.getItem() == ModItems.circuit || stack.getItem() == ModItems.circuit_damaged) return meta == EnumCircuitType.CHIP_DIGAMMA.ordinal();
		return false;
	}

	/** True if anything in a recipe ingredient/result object (stack, array, list, AStack) is hidden */
	public static boolean containsHidden(Object o) {
		if(o == null) return false;
		if(o instanceof ItemStack) return isHiddenFromNEI((ItemStack) o);
		if(o instanceof AStack) {
			List<ItemStack> list = ((AStack) o).extractForNEI();
			if(list.isEmpty()) return o instanceof MetaStack; // a unified recipe with only hidden inputs
			for(ItemStack s : list) if(isHiddenFromNEI(s)) return true;
			return false;
		}
		if(o instanceof Object[]) { for(Object e : (Object[]) o) if(containsHidden(e)) return true; return false; }
		if(o instanceof Iterable) { for(Object e : (Iterable) o) if(containsHidden(e)) return true; return false; }
		return false;
	}

	/** A generic recipe that NEI should not list */
	public static boolean isHiddenFromNEI(GenericRecipe recipe) {
		if(recipe.inputItem != null) for(AStack a : recipe.inputItem) if(containsHidden(a)) return true;
		if(recipe.outputItem != null) for(IOutput out : recipe.outputItem) if(containsHidden(out.getAllPossibilities())) return true;
		return false;
	}

	public static int encodeCrystal(CrystalKind kind, ChipQuality q) {
		return kind.ordinal() * ChipQuality.values().length + q.ordinal();
	}

	public static CrystalKind crystalKind(int meta) {
		return CrystalKind.byOrdinal(meta / ChipQuality.values().length);
	}

	public static ChipQuality crystalQuality(int meta) {
		return ChipQuality.byOrdinal(meta % ChipQuality.values().length);
	}
}
