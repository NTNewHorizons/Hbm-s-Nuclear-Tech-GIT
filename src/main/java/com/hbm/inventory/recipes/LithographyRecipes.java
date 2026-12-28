package com.hbm.inventory.recipes;

import static com.hbm.inventory.OreDictManager.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.hbm.blocks.ModBlocks;
import com.hbm.config.ClientConfig;
import com.hbm.config.ElectronicsConfig;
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
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.tileentity.machine.TileEntityMachineLithograph.Exposure;
import com.hbm.util.ChipQuality;
import com.hbm.util.ItemStackUtil;
import com.hbm.util.i18n.I18nUtil;
import com.hbm.util.Tuple.Pair;
import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;
import com.hbm.items.machine.ItemFluidIcon;

import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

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

	private static String id(CrystalKind kind) { return kind.name().toLowerCase(Locale.US); }
	private static String id(ChipQuality quality) { return quality.name().toLowerCase(Locale.US); }

	/** Whether the kind has recipes at all */
	private static boolean isEnabled(CrystalKind kind) { return ElectronicsConfig.cursedChips || !kind.isCursed(); }

	/** Chips that come out of packaging, so there is a damaged version (the press makes plain microchips) */
	public static boolean canBeDamaged(EnumCircuitType type) {
		return ChipQuality.isChip(type.ordinal()) && type != EnumCircuitType.CHIP && (ElectronicsConfig.cursedChips || type != EnumCircuitType.CHIP_DIGAMMA);
	}

	private static ComparableStack wafer(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		return new ComparableStack(ModItems.litho_wafer, 1, ItemLithoWafer.encode(kind, layers, phase, quality));
	}

	/*
	 * Chemical plant: photoresist, coating, etching and stripping. The steps of all wafers that use the same fluids
	 * share an auto switch group, so a machine is only set up once per fluid.
	 */
	public static void registerChemicalPlant(ChemicalPlantRecipes set) {
		if(!ElectronicsConfig.photolithography) return;

		set.register(new GenericRecipe("chem.photoresist").setupNamed(100, 1_000).setIcon(ModItems.fluid_icon, Fluids.PHOTORESIST.getID())
				.inputItems(new OreDictStack(ANY_PLASTIC.ingot(), 1))
				.inputFluids(new FluidStack(Fluids.SOLVENT, 500))
				.outputFluids(new FluidStack(Fluids.PHOTORESIST, 1_000)));

		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			for(int layer = 0; layer < kind.getLayers(); layer++) {
				int phase = layer == 0 && kind.needsImplantation() ? ItemLithoWafer.PHASE_IMPLANTED : ItemLithoWafer.PHASE_CLEAN;
				set.register(new GenericRecipe("chem.lithoCoat." + id(kind) + "." + layer).setup(60, 500).setNameWrapper("lithography.recipe.coat")
						.inputItems(wafer(kind, layer, phase, ChipQuality.NONE))
						.inputFluids(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT))
						.inputFluidsEx(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT * 2))
						.outputItems(ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE))
						.setGroup("autoswitch.lithoCoat", set));
			}
		}

		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			for(int layer = 1; layer < kind.getLayers(); layer++) registerEtching(set, kind, layer, ChipQuality.NONE);
			for(ChipQuality quality : finalQualities(kind)) registerEtching(set, kind, kind.getLayers(), quality);
		}

		// a damaged wafer goes back to a bare wafer, part of the substrate is lost
		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			registerStripping(set, "chem.lithoStrip." + id(kind), kind, wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED));
			registerStripping(set, "chem.lithoStrip." + id(kind) + ".scrap", kind, wafer(kind, 0, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED));
		}
	}

	private static void registerEtching(ChemicalPlantRecipes set, CrystalKind kind, int layers, ChipQuality quality) {
		FluidType etchant = kind.getEtchant();
		set.register(new GenericRecipe("chem.lithoEtch." + id(kind) + "." + (quality == ChipQuality.NONE ? layers : id(quality))).setup(80, 1_000).setNameWrapper("lithography.recipe.etch")
				.inputItems(wafer(kind, layers, ItemLithoWafer.PHASE_EXPOSED, quality))
				.inputFluids(new FluidStack(Fluids.SOLVENT, SOLVENT_PER_ETCH), new FluidStack(etchant, ETCHANT_PER_ETCH))
				.inputFluidsEx(new FluidStack(Fluids.SOLVENT, SOLVENT_PER_ETCH * 2), new FluidStack(etchant, ETCHANT_PER_ETCH * 2))
				.outputItems(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_CLEAN, quality))
				.setGroup("autoswitch.lithoEtch." + etchant.getName().toLowerCase(Locale.US), set));
	}

	private static void registerStripping(ChemicalPlantRecipes set, String name, CrystalKind kind, ComparableStack in) {
		set.register(new GenericRecipe(name).setup(100, 500).setNameWrapper("lithography.recipe.strip")
				.inputItems(in)
				.inputFluids(new FluidStack(Fluids.SOLVENT, 1_000))
				.outputItems(new ChanceOutput(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE), 0.75F))
				.setIconToFirstIngredient().setGroup("autoswitch.lithoStrip", set));
	}

	public static int waferMaxMeta() { return ItemLithoWafer.encode(CrystalKind.values()[CrystalKind.values().length - 1], 15, 3, ChipQuality.values()[ChipQuality.values().length - 1]); }
	public static int crystalMaxMeta() { return encodeCrystal(CrystalKind.values()[CrystalKind.values().length - 1], ChipQuality.values()[ChipQuality.values().length - 1]); }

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

	/** Finished (all layers, etched) wafer */
	public static boolean isDiceable(int meta) {
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		return ItemLithoWafer.getPhase(meta) == ItemLithoWafer.PHASE_CLEAN && ItemLithoWafer.getLayers(meta) == kind.getLayers() && isFinal(kind, ItemLithoWafer.getQuality(meta));
	}

	/** {layers, phase} of every damaged wafer state: finished (clean or exposed) and scrap (exposed, no layers) */
	private static int[][] damagedStates(CrystalKind kind) {
		int layers = kind.getLayers();
		return new int[][] {{layers, ItemLithoWafer.PHASE_CLEAN}, {layers, ItemLithoWafer.PHASE_EXPOSED}, {0, ItemLithoWafer.PHASE_EXPOSED}};
	}

	/** Nuggets of what a wafer, crystal or chip is made of */
	private static ItemStack substrate(boolean gaas, int amount) {
		return new ItemStack(gaas ? ModItems.nugget_gaas : ModItems.nugget_silicon, amount);
	}

	/** Every chip a kind is packaged into */
	public static EnumCircuitType[] getChips(CrystalKind kind) {
		if(kind == CrystalKind.GAAS) return new EnumCircuitType[] {EnumCircuitType.GASCHIP, EnumCircuitType.HFCHIP, EnumCircuitType.MOLYCHIP};
		return new EnumCircuitType[] {kind.getChip()};
	}

	private static boolean isGaAs(EnumCircuitType chip) {
		return chip == EnumCircuitType.GASCHIP || chip == EnumCircuitType.HFCHIP || chip == EnumCircuitType.MOLYCHIP;
	}

	public static ChipQuality[] finalQualities(CrystalKind kind) {
		if(kind.isCursed()) return new ChipQuality[] {ChipQuality.CURSED, ChipQuality.DAMAGED};
		return new ChipQuality[] {ChipQuality.PERFECT, ChipQuality.IMPRECISE, ChipQuality.DAMAGED};
	}

	/*
	 * Assembly machine: bare wafers, dicing, packaging and downgrades. Dicing and packaging switch by wafer and crystal.
	 */
	public static void registerAssembler(AssemblyMachineRecipes set) {
		if(!ElectronicsConfig.photolithography) return;

		// bare wafers (substrates)
		bareWafer(set, CrystalKind.LOGIC, 100, 500, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.SILICON));
		bareWafer(set, CrystalKind.BISMUTH, 150, 1_000, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.SILICON), new OreDictStack(ANY_BISMOID.nugget(), 1))
				.setPools528(GenericRecipes.POOL_PREFIX_528 + "chip_bismoid");
		bareWafer(set, CrystalKind.QUANTUM, 200, 5_000, new FluidStack(Fluids.PEROXIDE, 250),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(BSCCO.wireDense(), 1), new ComparableStack(ModItems.pellet_charged, 1))
				.setPools528(GenericRecipes.POOL_PREFIX_528 + "chip_quantum");
		bareWafer(set, CrystalKind.GAAS, 150, 2_000, new FluidStack(Fluids.PEROXIDE, 100),
				new ComparableStack(ModItems.circuit, 1, EnumCircuitType.GAAS));
		bareWafer(set, CrystalKind.DENSE, 300, 20_000, new FluidStack(Fluids.PEROXIDE, 500),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(OSMIRIDIUM.nugget(), 1));
		if(isEnabled(CrystalKind.DIGAMMA)) bareWafer(set, CrystalKind.DIGAMMA, 300, 50_000, new FluidStack(Fluids.PEROXIDE, 500),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(DNT.nugget(), 1));

		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			for(ChipQuality quality : finalQualities(kind)) {
				set.register(new GenericRecipe("ass.lithoDice." + id(kind) + "." + id(quality)).setup(100, 500).setNameWrapper("lithography.recipe.dice")
						.inputItems(wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, quality))
						.inputFluids(new FluidStack(Fluids.WATER, 1_000))
						.outputItems(new ItemStack(ModItems.litho_crystal, quality == ChipQuality.PERFECT ? kind.dies * 2 : kind.dies, encodeCrystal(kind, quality)))
						.setGroup("autoswitch.lithoDice", set));
			}
		}

		for(CrystalKind kind : CrystalKind.values()) if(isEnabled(kind)) registerPackaging(set, "ass.lithoPackage." + id(kind), "autoswitch.lithoPackage", kind, kind.getChip());
		// the same crystal makes three chips, so these are groups of their own
		registerPackaging(set, "ass.lithoPackage.hf", "autoswitch.lithoPackage.hf", CrystalKind.GAAS, EnumCircuitType.HFCHIP, new ComparableStack(ModItems.nugget_hafnium));
		registerPackaging(set, "ass.lithoPackage.mo", "autoswitch.lithoPackage.mo", CrystalKind.GAAS, EnumCircuitType.MOLYCHIP, new ComparableStack(ModItems.powder_molysite));

		// leftover perfect crystals can be mixed with the imprecise ones
		for(CrystalKind kind : CrystalKind.values()) {
			if(kind.isCursed()) continue;
			set.register(new GenericRecipe("ass.lithoDowngradeCrystal." + id(kind)).setup(20, 250).setNameWrapper("lithography.recipe.downgrade")
					.inputItems(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.PERFECT)))
					.outputItems(new ItemStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.IMPRECISE))));
		}

		// a damaged finished wafer becomes an imprecise finished wafer of the kind below
		for(CrystalKind kind : CrystalKind.values()) {
			CrystalKind lower = kind.getLowerKind();
			if(lower == null) continue;
			set.register(new GenericRecipe("ass.lithoDowngrade." + id(kind)).setup(200, 1_000).setNameWrapper("lithography.recipe.downgrade")
					.inputItems(wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED))
					.inputFluids(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT))
					.outputItems(ItemLithoWafer.make(lower, lower.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE)));
		}
	}

	private static void registerPackaging(AssemblyMachineRecipes set, String name, String group, CrystalKind kind, EnumCircuitType chip, AStack... extra) {
		for(ChipQuality quality : finalQualities(kind)) {
			List<AStack> in = new ArrayList<>();
			in.add(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, quality)));
			in.add(new ComparableStack(ModItems.plate_polymer, 1));
			in.add(new OreDictStack(GOLD.wireFine(), 2));
			for(AStack stack : extra) in.add(stack);
			set.register(new GenericRecipe(name + "." + id(quality)).setup(60, 250)
					.inputItems(in.toArray(new AStack[0]))
					.outputItems(packagedChip(chip, quality))
					.setGroup(group, set));
		}
	}

	/** Chip of a packaged crystal: damaged crystals make damaged chips, cursed ones the (untagged) digamma chip */
	public static ItemStack packagedChip(EnumCircuitType chip, ChipQuality q) {
		if(q == ChipQuality.DAMAGED) return new ItemStack(ModItems.circuit_damaged, 1, chip.ordinal());
		return ChipQuality.apply(new ItemStack(ModItems.circuit, 1, chip.ordinal()), q == ChipQuality.CURSED ? ChipQuality.NONE : q);
	}

	/**
	 * ME Data Bridge. Needs AE2 (processors) and OpenComputers (the computer that keeps the items), so there is no recipe
	 * without both. Only a connector: its capacity is the drive space of the computer, so there are no tiers.
	 */
	public static void registerBridge(AssemblyMachineRecipes set) {
		if(!ElectronicsConfig.meDataBridge) return;
		if(!cpw.mods.fml.common.Loader.isModLoaded("appliedenergistics2") || !cpw.mods.fml.common.Loader.isModLoaded("OpenComputers")) return;
		net.minecraft.item.Item ae = cpw.mods.fml.common.registry.GameRegistry.findItem("appliedenergistics2", "item.ItemMultiMaterial");
		if(ae == null) return;
		set.register(new GenericRecipe("ass.meBridge1").setup(400, 2_000)
				.inputItems(new OreDictStack(STEEL.plate(), 8), new ComparableStack(ModItems.circuit, 8, bridgeChip()), new ComparableStack(ae, 2, 22), new ComparableStack(ae, 2, 23), new ComparableStack(ae, 2, 24), new OreDictStack(GOLD.wireFine(), 16))
				.outputItems(new ItemStack(ModBlocks.machine_me_bridge, 1, 0)));
	}

	/** Logic chips only exist with photolithography, plain microchips take their place without */
	public static EnumCircuitType bridgeChip() {
		return ElectronicsConfig.photolithography ? EnumCircuitType.CHIP_LOGIC : EnumCircuitType.CHIP;
	}

	private static GenericRecipe bareWafer(AssemblyMachineRecipes set, CrystalKind kind, int duration, long power, FluidStack fluid, AStack... inputs) {
		GenericRecipe recipe = new GenericRecipe("ass.lithoWafer." + id(kind)).setup(duration, power)
				.inputItems(inputs)
				.inputFluids(fluid)
				.outputItems(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE));
		set.register(recipe);
		return recipe;
	}

	/*
	 * Cyclotron (528): ion implantation of bare wafers. Bombarding the substrate with ions is what doping is.
	 */
	public static void registerCyclotron(CyclotronRecipes set) {
		if(!ElectronicsConfig.photolithography || !GeneralConfig.enable528) return;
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
		if(!ElectronicsConfig.photolithography) return;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			for(int[] state : damagedStates(kind)) {
				ShredderRecipes.setRecipe(new ComparableStack(ModItems.litho_wafer, 1, ItemLithoWafer.encode(kind, state[0], state[1], ChipQuality.DAMAGED)), substrate(kind == CrystalKind.GAAS, 4));
			}
			ShredderRecipes.setRecipe(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.DAMAGED)), substrate(kind == CrystalKind.GAAS, 1));
		}
		for(EnumCircuitType type : EnumCircuitType.values()) {
			if(canBeDamaged(type)) ShredderRecipes.setRecipe(new ComparableStack(ModItems.circuit_damaged, 1, type.ordinal()), substrate(isGaAs(type), 1));
		}
	}

	/*
	 * Centrifuge: full recycling of damaged crystals and chips. It only gives back what went in: a bare crystal is
	 * silicon or gallium arsenide (the dopant of a whole wafer is spread over its crystals, too little to recover), a packaged chip also
	 * returns the gold of its bond wires and the polymer of its case.
	 */
	public static void registerCentrifuge() {
		if(!ElectronicsConfig.photolithography) return;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!isEnabled(kind)) continue;
			CentrifugeRecipes.recipes.put(new ComparableStack(ModItems.litho_crystal, 1, encodeCrystal(kind, ChipQuality.DAMAGED)), new ItemStack[] {substrate(kind == CrystalKind.GAAS, 1)});
		}
		for(EnumCircuitType type : EnumCircuitType.values()) {
			if(!canBeDamaged(type)) continue;
			CentrifugeRecipes.recipes.put(new ComparableStack(ModItems.circuit_damaged, 1, type.ordinal()), new ItemStack[] {
					substrate(isGaAs(type), 1), new ItemStack(net.minecraft.init.Items.gold_nugget, 1), new ItemStack(ModItems.powder_polymer, 1)});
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

	/**
	 * Exposure recipes for NEI, one page per layer: coated wafer + FEL crystal + coolant -> exposed wafer.
	 * The last layer shows its possible qualities (only one of them comes out).
	 */
	public static List<Pair<Object, Object>> getExposureRecipes() {
		List<Pair<Object, Object>> list = new ArrayList<>();
		List<ItemStack> coolantList = new ArrayList<>();
		List<GenericRecipe> exposures = new ArrayList<>();
		for(GenericRecipe recipe : LithographExposureRecipes.INSTANCE.recipeOrderedList) {
			if(LithographExposureRecipes.coolantOf(recipe) == null) continue;
			coolantList.add(ItemFluidIcon.make(recipe.inputFluid[0]));
			exposures.add(recipe);
		}
		if(coolantList.isEmpty()) return list;
		ItemStack[] coolants = coolantList.toArray(new ItemStack[0]);
		for(CrystalKind kind : CrystalKind.values()) {
			if(isHiddenFromNEI(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE))) continue;
			int layers = kind.getLayers();
			for(int layer = 0; layer < layers; layer++) {
				Object[] in = new Object[] {
						ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE),
						getLaserCrystal(kind),
						coolants
				};
				Object out;
				if(layer + 1 < layers) {
					out = ItemLithoWafer.make(kind, layer + 1, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.NONE);
				} else {
					ChipQuality[] qualities = finalQualities(kind);
					ItemStack[] outs = new ItemStack[qualities.length];
					for(int q = 0; q < qualities.length; q++) {
						List<String> tooltip = new ArrayList<>();
						tooltip.add(EnumChatFormatting.GRAY + I18nUtil.resolveKey("lithography.nei.oneOf"));
						for(GenericRecipe recipe : exposures) tooltip.add(recipe.getLocalizedName() + ": " + qualities[q].color + LithographExposureRecipes.chance(new Exposure(recipe, kind, 0, 0), qualities[q]));
						outs[q] = ItemStackUtil.addTooltipToStack(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_EXPOSED, qualities[q]), tooltip.toArray(new String[0]));
					}
					out = outs;
				}
				list.add(new Pair<Object, Object>(in, out));
			}
		}
		return list;
	}

	/**
	 * The digamma (cursed) branch is a secret: its wafers, crystals and chips and every recipe that uses them
	 * stay out of NEI, unless the client shows secrets. The recipes still work.
	 */
	public static boolean isHiddenFromNEI(ItemStack stack) {
		return hidesSecrets() && isSecret(stack);
	}

	private static boolean hidesSecrets() {
		return ClientConfig.NEI_HIDE_SECRETS.get() || !ElectronicsConfig.cursedChips;
	}

	private static boolean isSecret(ItemStack stack) {
		if(stack == null || stack.getItem() == null) return false;
		int meta = stack.getItemDamage();
		if(stack.getItem() == ModItems.litho_wafer) return ItemLithoWafer.getKind(meta) == CrystalKind.DIGAMMA;
		if(stack.getItem() == ModItems.litho_crystal) return crystalKind(meta) == CrystalKind.DIGAMMA;
		if(stack.getItem() == ModItems.circuit || stack.getItem() == ModItems.circuit_damaged) return meta == EnumCircuitType.CHIP_DIGAMMA.ordinal();
		return false;
	}

	/** True if anything in a recipe ingredient/result object (stack, array, list, AStack) is hidden */
	public static boolean containsHidden(Object o) {
		return hidesSecrets() && containsSecret(o);
	}

	private static boolean containsSecret(Object o) {
		if(o == null) return false;
		if(o instanceof ItemStack) return isSecret((ItemStack) o);
		if(o instanceof AStack) {
			for(ItemStack s : ((AStack) o).extractForNEI()) if(isSecret(s)) return true;
			return false;
		}
		if(o instanceof Object[]) { for(Object e : (Object[]) o) if(containsSecret(e)) return true; return false; }
		if(o instanceof Iterable) { for(Object e : (Iterable) o) if(containsSecret(e)) return true; return false; }
		return false;
	}

	/** Answers per recipe, worked out once: NEI asks for every recipe of every machine on each lookup */
	private static final java.util.Map<GenericRecipe, Boolean> secretRecipes = new java.util.WeakHashMap<>();

	/** A generic recipe that NEI should not list */
	public static boolean isHiddenFromNEI(GenericRecipe recipe) {
		if(!hidesSecrets()) return false;
		Boolean secret = secretRecipes.get(recipe);
		if(secret == null) {
			secret = false;
			if(recipe.inputItem != null) for(AStack a : recipe.inputItem) if(containsSecret(a)) secret = true;
			if(recipe.outputItem != null) for(IOutput out : recipe.outputItem) if(containsSecret(out.getAllPossibilities())) secret = true;
			secretRecipes.put(recipe, secret);
		}
		return secret;
	}

	/** What tells apart recipes whose products share a name: the layer, the quality or the source wafer. Null for all other recipes. */
	public static String getLabel(GenericRecipe recipe) {
		if(recipe.inputItem == null || recipe.inputItem.length == 0 || !(recipe.inputItem[0] instanceof ComparableStack)) return null;
		ComparableStack in = (ComparableStack) recipe.inputItem[0];
		if(in.item == ModItems.litho_crystal) {
			ChipQuality quality = crystalQuality(in.meta);
			return quality == ChipQuality.DAMAGED ? null : I18nUtil.resolveKey(quality.getUnlocalized()); // damaged chips have it in their name
		}
		if(in.item != ModItems.litho_wafer) return null;

		CrystalKind kind = ItemLithoWafer.getKind(in.meta);
		int layers = ItemLithoWafer.getLayers(in.meta);
		int phase = ItemLithoWafer.getPhase(in.meta);
		ChipQuality quality = ItemLithoWafer.getQuality(in.meta);
		if(recipe.outputItem != null && recipe.outputItem.length > 0 && recipe.outputItem[0] instanceof ChanceOutput) {
			ItemStack out = ((ChanceOutput) recipe.outputItem[0]).stack;
			if(out.getItem() == ModItems.litho_wafer && ItemLithoWafer.getKind(out) != kind) return I18nUtil.resolveKey("lithography.label.from", I18nUtil.resolveKey(kind.getUnlocalized()));
		}
		if(quality == ChipQuality.DAMAGED && layers == 0) return I18nUtil.resolveKey("lithography.label.scrapped");
		if(quality != ChipQuality.NONE) return I18nUtil.resolveKey(quality.getUnlocalized());
		return I18nUtil.resolveKey("lithography.gui.layer", phase == ItemLithoWafer.PHASE_EXPOSED ? layers : layers + 1, kind.getLayers());
	}

	public static int encodeCrystal(CrystalKind kind, ChipQuality q) {
		return kind.ordinal() * ChipQuality.META_RANGE + q.ordinal();
	}

	public static CrystalKind crystalKind(int meta) {
		return CrystalKind.byOrdinal(meta / ChipQuality.META_RANGE);
	}

	public static ChipQuality crystalQuality(int meta) {
		return ChipQuality.byOrdinal(meta % ChipQuality.META_RANGE);
	}
}
