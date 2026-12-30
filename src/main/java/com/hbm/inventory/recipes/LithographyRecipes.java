package com.hbm.inventory.recipes;

import static com.hbm.inventory.OreDictManager.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;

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
import com.hbm.items.machine.ItemLithoCrystal;
import com.hbm.items.machine.ItemLithoWafer;
import com.hbm.tileentity.machine.TileEntityMachineLithograph.Exposure;
import com.hbm.util.ChipQuality;
import com.hbm.util.InventoryUtil;
import com.hbm.util.ItemStackUtil;
import com.hbm.util.i18n.I18nUtil;
import com.hbm.util.Tuple.Pair;
import com.hbm.inventory.recipes.loader.GenericRecipes.IOutput;

import cpw.mods.fml.common.registry.GameRegistry;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

/**
 * Photolithography: crystal kinds and every recipe of the chain.
 * <pre>
 * bare wafer (assembler) -> [optional prep (implant/anneal/passivate/polish) -> coat (chem plant)
 *   -> expose (lithograph) -> etch (chem plant)] x layers
 *   -> dicing (assembler) -> crystals {kind, quality} -> packaging (assembler) -> chip {quality}
 * </pre>
 * The dice are rolled once, on the last exposure. All other steps are deterministic.
 */
public class LithographyRecipes {

	public static enum CrystalKind {
		//		wavelength				layers	528	ticks	HE/t		perf	dmg		dies	color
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

		/** Whether the kind has recipes at all */
		public boolean isEnabled() {
			return ElectronicsConfig.cursedChips || !isCursed();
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

		/** More advanced circuits need a more advanced process solvent for every etch */
		public FluidType getSolvent() {
			switch(this) {
			case LOGIC: return Fluids.SOLVENT;
			case BISMUTH: return Fluids.MINSOL;
			case QUANTUM:
			case GAAS: return Fluids.RADIOSOLVENT;
			default: return Fluids.SCHRABIDIC;
			}
		}

		/** Solvent consumed per etch in mB */
		public int getSolventAmount() {
			switch(this) {
			case LOGIC: return 250;
			case BISMUTH:
			case QUANTUM:
			case GAAS: return 500;
			default: return 1_000;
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

	/**
	 * Extra surface preparation needed before coating a certain layer. These steps sit between the etch of one layer
	 * and the coat of the next, so advanced chips are no longer just the same coat/expose/etch loop repeated.
	 */
	public static enum Prep {
		NONE(-1, null),
		ANNEAL(ItemLithoWafer.PHASE_ANNEALED, "anneal"),
		PASSIVATE(ItemLithoWafer.PHASE_PASSIVATED, "passivate"),
		POLISH(ItemLithoWafer.PHASE_POLISHED, "polish"),
		IMPLANT(ItemLithoWafer.PHASE_IMPLANTED, "implant");

		/** Phase a wafer gets from this step (also the phase the coating recipe expects) */
		public final int phase;
		public final String key;

		Prep(int phase, String key) {
			this.phase = phase;
			this.key = key;
		}
	}

	/**
	 * The extra step required before coating the given layer of this kind, NONE if the clean wafer can be coated directly.
	 * The order follows the real process: implant first, anneal after it to activate the dopants, planarize before the
	 * next fine layer, and passivate the surface before a later layer goes on top.
	 */
	public static Prep prep(CrystalKind kind, int layer) {
		if(layer == 0 && kind.needsImplantation()) return Prep.IMPLANT;
		switch(kind) {
		case LOGIC: return Prep.NONE;
		// In 528 mode bismuth is implanted as a bare wafer, so this anneal activates that implant; otherwise it repairs etch damage.
		case BISMUTH: return layer == 1 ? Prep.ANNEAL : Prep.NONE;
		case QUANTUM:
			switch(layer) {
			case 1: return Prep.IMPLANT; // well doping
			case 2: return Prep.ANNEAL; // activate the implant after the next layer
			case 3: return Prep.POLISH; // planarize before the final fine layer
			default: return Prep.NONE;
			}
		// Sulfur passivation of the III-V surface before the second layer.
		case GAAS: return layer == 1 ? Prep.PASSIVATE : Prep.NONE;
		case DENSE:
			switch(layer) {
			case 1: return Prep.POLISH; // CMP after the first layer
			case 2: return Prep.IMPLANT; // deep doping
			case 3: return Prep.ANNEAL; // dopant activation after the implant
			case 4: return Prep.PASSIVATE; // nitride/hydrogen passivation before the last layer
			default: return Prep.NONE;
			}
		case DIGAMMA: return layer == 0 ? Prep.IMPLANT : Prep.NONE;
		default: return Prep.NONE;
		}
	}

	/** Phase the wafer must have to be coated for the given layer */
	public static int coatInputPhase(CrystalKind kind, int layer) {
		Prep prep = prep(kind, layer);
		if(prep != Prep.NONE) return prep.phase;
		return ItemLithoWafer.PHASE_CLEAN;
	}

	/** Machine passes from bare wafer assembly through dicing into crystals. */
	public static String getStepLabel(int meta, boolean next) {
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		int phase = ItemLithoWafer.getPhase(meta);
		int layers = ItemLithoWafer.getLayers(meta);
		// Exposed wafers already record the new layer, but still need etching.
		int finishedLayers = phase == ItemLithoWafer.PHASE_EXPOSED ? layers - 1 : layers;
		int step = stepsAfterEtching(kind, finishedLayers);
		if(phase != ItemLithoWafer.PHASE_CLEAN) {
			if(prep(kind, finishedLayers) != Prep.NONE) step++;
			if(phase == ItemLithoWafer.PHASE_COATED) step++;
			if(phase == ItemLithoWafer.PHASE_EXPOSED) step += 2;
		}
		int total = stepsAfterEtching(kind, kind.getLayers()) + 1; // Dicing
		return I18nUtil.resolveKey("lithography.steps", step + (next ? 1 : 0), total);
	}

	private static int stepsAfterEtching(CrystalKind kind, int layers) {
		int steps = 1 + layers * 3; // Bare wafer assembly, then coating, exposure and etching per layer
		for(int layer = 0; layer < layers; layer++) if(prep(kind, layer) != Prep.NONE) steps++;
		return steps;
	}

	/** Coolant per exposure in mB */
	public static final int COOLANT_PER_EXPOSURE = 1_000;
	public static final int PHOTORESIST_PER_COAT = 250;
	public static final int ETCHANT_PER_ETCH = 500;

	public static String id(CrystalKind kind) { return kind.name().toLowerCase(Locale.US); }
	public static String id(ChipQuality quality) { return quality.name().toLowerCase(Locale.US); }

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
			if(!kind.isEnabled()) continue;
			for(int layer = 0; layer < kind.getLayers(); layer++) {
				int phase = coatInputPhase(kind, layer);
				set.register(new GenericRecipe("chem.lithoCoat." + id(kind) + "." + layer).setup(60, 500).setNameWrapper("lithography.recipe.coat")
						.inputItems(wafer(kind, layer, phase, ChipQuality.NONE))
						.inputFluids(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT))
						.inputFluidsEx(new FluidStack(Fluids.PHOTORESIST, PHOTORESIST_PER_COAT * 2))
						.outputItems(ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_COATED, ChipQuality.NONE))
						.setGroup("autoswitch.lithoCoat", set));
				if(prep(kind, layer) == Prep.PASSIVATE) registerPassivation(set, kind, layer);
			}
		}

		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			for(int layer = 1; layer < kind.getLayers(); layer++) registerEtching(set, kind, layer, ChipQuality.NONE);
			for(ChipQuality quality : finalQualities(kind)) registerEtching(set, kind, kind.getLayers(), quality);
		}

		// a wafer that did not turn out well goes back to a bare wafer, part of the substrate is lost
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			registerStripping(set, "chem.lithoStrip." + id(kind), kind, wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED));
			if(!kind.isCursed()) registerStripping(set, "chem.lithoStrip." + id(kind) + ".imprecise", kind, wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE));
			registerStripping(set, "chem.lithoStrip." + id(kind) + ".scrap", kind, wafer(kind, 0, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED));
		}
	}

	/** Auto switch group of an etch: both the etchant and the solvent decide which recipes can share a setup */
	public static String etchGroup(CrystalKind kind) {
		return "autoswitch.lithoEtch." + kind.getEtchant().getName().toLowerCase(Locale.US) + "." + kind.getSolvent().getName().toLowerCase(Locale.US);
	}

	private static void registerEtching(ChemicalPlantRecipes set, CrystalKind kind, int layers, ChipQuality quality) {
		FluidType etchant = kind.getEtchant();
		FluidType solvent = kind.getSolvent();
		int solventAmount = kind.getSolventAmount();
		set.register(new GenericRecipe("chem.lithoEtch." + id(kind) + "." + (quality == ChipQuality.NONE ? layers : id(quality))).setup(80, 1_000).setNameWrapper("lithography.recipe.etch")
				.inputItems(wafer(kind, layers, ItemLithoWafer.PHASE_EXPOSED, quality))
				.inputFluids(new FluidStack(solvent, solventAmount), new FluidStack(etchant, ETCHANT_PER_ETCH))
				.inputFluidsEx(new FluidStack(solvent, solventAmount * 2), new FluidStack(etchant, ETCHANT_PER_ETCH * 2))
				.outputItems(ItemLithoWafer.make(kind, layers, ItemLithoWafer.PHASE_CLEAN, quality))
				.setGroup(etchGroup(kind), set));
	}

	/** Chemical plant passivation step before a special layer: clean wafer -> passivated wafer */
	private static void registerPassivation(ChemicalPlantRecipes set, CrystalKind kind, int layer) {
		FluidStack[] normal, expensive;
		if(kind == CrystalKind.GAAS) {
			// sulfur/ammonia passivation of the III-V surface
			normal = new FluidStack[] {new FluidStack(Fluids.SOURGAS, 500), new FluidStack(Fluids.AMMONIA, 250)};
			expensive = new FluidStack[] {new FluidStack(Fluids.SOURGAS, 1_000), new FluidStack(Fluids.AMMONIA, 500)};
		} else {
			// nitride/hydrogen passivation of high-density silicon
			normal = new FluidStack[] {new FluidStack(Fluids.NITROGEN, 500), new FluidStack(Fluids.HYDROGEN, 250)};
			expensive = new FluidStack[] {new FluidStack(Fluids.NITROGEN, 1_000), new FluidStack(Fluids.HYDROGEN, 500)};
		}
		set.register(new GenericRecipe("chem.lithoPassivate." + id(kind) + "." + layer).setup(100, 1_000).setNameWrapper("lithography.recipe.passivate")
				.inputItems(wafer(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE))
				.inputFluids(normal)
				.inputFluidsEx(expensive)
				.outputItems(ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_PASSIVATED, ChipQuality.NONE))
				.setIconToFirstIngredient());
	}

	private static void registerStripping(ChemicalPlantRecipes set, String name, CrystalKind kind, ComparableStack in) {
		set.register(new GenericRecipe(name).setup(100, 500).setNameWrapper("lithography.recipe.strip")
				.inputItems(in)
				.inputFluids(new FluidStack(Fluids.SOLVENT, 1_000))
				.outputItems(new ChanceOutput(ItemLithoWafer.make(kind, 0, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE), 0.75F))
				.setIconToFirstIngredient().setGroup("autoswitch.lithoStrip", set));
	}

	private static boolean isFinal(CrystalKind kind, ChipQuality q) {
		return Arrays.asList(finalQualities(kind)).contains(q);
	}

	/** Wafer with layers still to go and in the phase its next layer's coating expects (clean, implanted/prepped, ...) */
	public static boolean isCoatable(int meta) {
		CrystalKind kind = ItemLithoWafer.getKind(meta);
		int layers = ItemLithoWafer.getLayers(meta);
		int phase = ItemLithoWafer.getPhase(meta);
		if(ItemLithoWafer.getQuality(meta) != ChipQuality.NONE || layers >= kind.getLayers()) return false;
		return phase == coatInputPhase(kind, layers);
	}

	/** Exposed wafer: an intermediate layer, or the last one with its rolled quality */
	public static boolean isEtchable(int meta) {
		if(ItemLithoWafer.getPhase(meta) != ItemLithoWafer.PHASE_EXPOSED) return false;
		CrystalKind kind = ItemLithoWafer.getKind(meta);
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

	/** Every chip a kind is packaged into */
	public static EnumCircuitType[] getChips(CrystalKind kind) {
		if(kind == CrystalKind.GAAS) return new EnumCircuitType[] {EnumCircuitType.GASCHIP, EnumCircuitType.HFCHIP, EnumCircuitType.MOLYCHIP};
		return new EnumCircuitType[] {kind.getChip()};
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
		if(CrystalKind.DIGAMMA.isEnabled()) bareWafer(set, CrystalKind.DIGAMMA, 300, 50_000, new FluidStack(Fluids.PEROXIDE, 500),
				new ComparableStack(ModItems.circuit, 2, EnumCircuitType.SILICON), new OreDictStack(DNT.nugget(), 1));

		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			for(int layer = 0; layer < kind.getLayers(); layer++) if(prep(kind, layer) == Prep.POLISH) registerPolishing(set, kind, layer);
			for(ChipQuality quality : finalQualities(kind)) {
				set.register(new GenericRecipe("ass.lithoDice." + id(kind) + "." + id(quality)).setup(100, 500).setNameWrapper("lithography.recipe.dice")
						.inputItems(wafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, quality))
						.inputFluids(new FluidStack(Fluids.WATER, 1_000))
						.outputItems(dicedCrystals(kind, quality))
						.setGroup("autoswitch.lithoDice", set));
			}
		}

		for(CrystalKind kind : CrystalKind.values()) if(kind.isEnabled()) registerPackaging(set, "ass.lithoPackage." + id(kind), "autoswitch.lithoPackage", kind, kind.getChip());
		// the same crystal makes three chips, so these are groups of their own
		registerPackaging(set, "ass.lithoPackage.hf", "autoswitch.lithoPackage.hf", CrystalKind.GAAS, EnumCircuitType.HFCHIP, new ComparableStack(ModItems.nugget_hafnium));
		registerPackaging(set, "ass.lithoPackage.mo", "autoswitch.lithoPackage.mo", CrystalKind.GAAS, EnumCircuitType.MOLYCHIP, new ComparableStack(ModItems.powder_molysite));

		// leftover perfect crystals can be mixed with the imprecise ones
		for(CrystalKind kind : CrystalKind.values()) {
			if(kind.isCursed()) continue;
			set.register(new GenericRecipe("ass.lithoDowngradeCrystal." + id(kind)).setup(20, 250).setNameWrapper("lithography.recipe.downgrade")
					.inputItems(new ComparableStack(ModItems.litho_crystal, 1, ItemLithoCrystal.encode(kind, ChipQuality.PERFECT)))
					.outputItems(ItemLithoCrystal.make(kind, ChipQuality.IMPRECISE, 1)));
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

	/** Assembly machine planarization (CMP) before a special layer: clean wafer + water + quartz -> polished wafer */
	private static void registerPolishing(AssemblyMachineRecipes set, CrystalKind kind, int layer) {
		set.register(new GenericRecipe("ass.lithoPolish." + id(kind) + "." + layer).setup(100, 500).setNameWrapper("lithography.recipe.polish")
				.inputItems(wafer(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE),
						new ComparableStack(ModItems.powder_quartz, 1))
				.inputFluids(new FluidStack(Fluids.WATER, 1_000))
				.inputFluidsEx(new FluidStack(Fluids.WATER, 2_000))
				.outputItems(ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_POLISHED, ChipQuality.NONE))
				.setGroup("autoswitch.lithoPolish", set));
	}

	/** Anneal smelting is registered from {@link AssemblyMachineRecipes#registerPost()} so it also exists when the assembler recipes come from a config file */
	private static boolean annealingRegistered = false;

	/** Furnace annealing before a special layer: clean wafer -> annealed wafer */
	public static void registerAnnealing() {
		if(!ElectronicsConfig.photolithography || annealingRegistered) return;
		annealingRegistered = true;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			for(int layer = 0; layer < kind.getLayers(); layer++) {
				if(prep(kind, layer) != Prep.ANNEAL) continue;
				GameRegistry.addSmelting(
						ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE),
						ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_ANNEALED, ChipQuality.NONE), 0.1F);
			}
		}
	}

	/** Crystals cut from one finished wafer */
	public static ItemStack dicedCrystals(CrystalKind kind, ChipQuality quality) {
		return ItemLithoCrystal.make(kind, quality, quality == ChipQuality.PERFECT ? kind.dies * 2 : kind.dies);
	}

	private static void registerPackaging(AssemblyMachineRecipes set, String name, String group, CrystalKind kind, EnumCircuitType chip, AStack... extra) {
		for(ChipQuality quality : finalQualities(kind)) {
			if(quality == ChipQuality.DAMAGED) continue; // can only be recycled
			List<AStack> in = new ArrayList<>();
			in.add(new ComparableStack(ModItems.litho_crystal, 1, ItemLithoCrystal.encode(kind, quality)));
			in.add(new ComparableStack(ModItems.plate_polymer, 1));
			in.add(new OreDictStack(GOLD.wireFine(), 2));
			for(AStack stack : extra) in.add(stack);
			set.register(new GenericRecipe(name + "." + id(quality)).setup(60, 250)
					.inputItems(in.toArray(new AStack[0]))
					.outputItems(packagedChip(chip, quality))
					.setGroup(group, set));
		}
	}

	/** Chip of a packaged crystal, cursed ones make the (untagged) digamma chip */
	public static ItemStack packagedChip(EnumCircuitType chip, ChipQuality q) {
		return ChipQuality.apply(new ItemStack(ModItems.circuit, 1, chip.ordinal()), q == ChipQuality.CURSED ? ChipQuality.NONE : q);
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
	 * Cyclotron: ion implantation. Bare wafers need it in 528 mode (except logic and digamma), and some intermediate
	 * layers of advanced chips need their own doping step even without 528.
	 */
	public static void registerCyclotron() {
		if(!ElectronicsConfig.photolithography) return;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			for(int layer = 0; layer < kind.getLayers(); layer++) {
				if(prep(kind, layer) != Prep.IMPLANT) continue;
				ComparableStack part;
				int amat;
				if(layer == 0 && kind.needsImplantation()) {
					part = new ComparableStack(kind == CrystalKind.QUANTUM || kind == CrystalKind.DENSE ? ModItems.part_carbon : ModItems.part_beryllium);
					amat = 5;
				} else {
					part = new ComparableStack(kind == CrystalKind.DIGAMMA ? ModItems.part_plutonium : ModItems.part_carbon);
					amat = kind == CrystalKind.DIGAMMA ? 100 : kind == CrystalKind.DENSE ? 25 : 10;
				}
				CyclotronRecipes.makeRecipe(part, wafer(kind, layer, ItemLithoWafer.PHASE_CLEAN, ChipQuality.NONE),
						ItemLithoWafer.make(kind, layer, ItemLithoWafer.PHASE_IMPLANTED, ChipQuality.NONE), amat);
			}
		}
	}

	/*
	 * Shredder: recover substrate from etched wafers and scrap from failed exposures.
	 */
	public static void registerShredder() {
		if(!ElectronicsConfig.photolithography) return;
		for(CrystalKind kind : CrystalKind.values()) {
			if(!kind.isEnabled()) continue;
			shredWafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.DAMAGED);
			shredWafer(kind, 0, ItemLithoWafer.PHASE_EXPOSED, ChipQuality.DAMAGED);
			if(kind.isCursed()) continue;
			shredWafer(kind, kind.getLayers(), ItemLithoWafer.PHASE_CLEAN, ChipQuality.IMPRECISE);
		}
	}

	private static void shredWafer(CrystalKind kind, int layers, int phase, ChipQuality quality) {
		ItemStack substrate = new ItemStack(kind == CrystalKind.GAAS ? ModItems.nugget_gaas : ModItems.nugget_silicon, 4);
		ShredderRecipes.setRecipe(wafer(kind, layers, phase, quality), substrate);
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
		List<GenericRecipe> exposures = LithographExposureRecipes.getExposures();
		if(exposures.isEmpty()) return list;
		ItemStack[] coolants = LithographExposureRecipes.getCoolants();
		for(CrystalKind kind : CrystalKind.values()) {
			if(isHiddenFromNEI(kind)) continue;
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

	public static boolean isHiddenFromNEI(CrystalKind kind) {
		return hidesSecrets() && kind.isCursed();
	}

	private static boolean hidesSecrets() {
		return ClientConfig.NEI_HIDE_SECRETS.get() || !ElectronicsConfig.cursedChips;
	}

	private static boolean isSecret(ItemStack stack) {
		if(stack == null || stack.getItem() == null) return false;
		int meta = stack.getItemDamage();
		if(stack.getItem() == ModItems.litho_wafer) return ItemLithoWafer.getKind(meta).isCursed();
		if(stack.getItem() == ModItems.litho_crystal) return ItemLithoCrystal.getKind(meta).isCursed();
		if(stack.getItem() == ModItems.circuit) return meta == EnumCircuitType.CHIP_DIGAMMA.ordinal();
		return false;
	}

	/** True if anything in a recipe ingredient/result object (stack, array, list, AStack) is hidden */
	public static boolean containsHidden(Object o) {
		return hidesSecrets() && containsSecret(o);
	}

	private static boolean containsSecret(Object o) {
		if(o == null) return false;
		for(ItemStack[] stacks : InventoryUtil.extractObject(o)) for(ItemStack stack : stacks) if(isSecret(stack)) return true;
		return false;
	}

	/** Answers per recipe, worked out once: NEI asks for every recipe of every machine on each lookup */
	private static final Map<GenericRecipe, Boolean> secretRecipes = new WeakHashMap<>();

	/** A generic recipe that NEI should not list */
	public static boolean isHiddenFromNEI(GenericRecipe recipe) {
		if(!hidesSecrets()) return false;
		Boolean secret = secretRecipes.get(recipe);
		if(secret == null) {
			secret = containsSecret(recipe.inputItem);
			if(recipe.outputItem != null) for(IOutput out : recipe.outputItem) if(containsSecret(out.getAllPossibilities())) secret = true;
			secretRecipes.put(recipe, secret);
		}
		return secret;
	}

	/** What tells apart recipes whose products share a name: the step, the quality or the source wafer. Null for all other recipes. */
	public static String getLabel(GenericRecipe recipe) {
		if(recipe.inputItem == null || recipe.inputItem.length == 0 || !(recipe.inputItem[0] instanceof ComparableStack)) return null;
		ComparableStack in = (ComparableStack) recipe.inputItem[0];
		if(in.item == ModItems.litho_crystal) return I18nUtil.resolveKey(ItemLithoCrystal.getQuality(in.meta).getUnlocalized());
		if(in.item != ModItems.litho_wafer) return null;

		CrystalKind kind = ItemLithoWafer.getKind(in.meta);
		int layers = ItemLithoWafer.getLayers(in.meta);
		ChipQuality quality = ItemLithoWafer.getQuality(in.meta);
		if(recipe.outputItem != null && recipe.outputItem.length > 0 && recipe.outputItem[0] instanceof ChanceOutput) {
			ItemStack out = ((ChanceOutput) recipe.outputItem[0]).stack;
			if(out.getItem() == ModItems.litho_wafer && ItemLithoWafer.getKind(out) != kind) return I18nUtil.resolveKey("lithography.label.from", I18nUtil.resolveKey(kind.getUnlocalized()));
		}
		if(quality == ChipQuality.DAMAGED && layers == 0) return I18nUtil.resolveKey("lithography.label.scrapped");
		if(quality != ChipQuality.NONE) return I18nUtil.resolveKey(quality.getUnlocalized());
		return getStepLabel(in.meta, true);
	}
}
