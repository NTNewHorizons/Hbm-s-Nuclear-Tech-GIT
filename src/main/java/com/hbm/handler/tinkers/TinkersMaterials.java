package com.hbm.handler.tinkers;

import static com.hbm.inventory.material.Mats.*;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.hbm.inventory.OreDictManager.DictFrame;
import com.hbm.inventory.material.Mats;
import com.hbm.inventory.material.NTMMaterial;

/**
 * Tinkers' Construct stats for NTM metals, plus the NTM materials that only exist for Tinkers' own metals.
 * Pure data, safe to load without Tinkers installed.
 */
public class TinkersMaterials {

	public static final int ID_BASE = 1700;

	public static final List<ToolStats> tools = new ArrayList<>();
	public static final HashMap<NTMMaterial, ToolStats> statsByMat = new HashMap<>();

	/** Tinkers material id for every NTM material that has one, NTM's own and the ones shared with Tinkers (iron, steel...) */
	public static final HashMap<NTMMaterial, Integer> ticIdByMat = new HashMap<>();
	public static final HashMap<Integer, NTMMaterial> matByTicId = new HashMap<>();

	public static NTMMaterial MAT_ARDITE;
	public static NTMMaterial MAT_MANYULLYN;
	public static NTMMaterial MAT_ALUMITE;
	public static NTMMaterial MAT_ALUBRASS;

	public static enum Trait {
		NONE,
		/** irradiates whoever holds it, hits irradiate the target */
		RADIOACTIVE,
		/** half of all durability loss is ignored */
		STURDY,
		/** slowly mends itself */
		SELF_FORGING,
		/** mines faster under the open sky */
		STARLIT,
		/** hits slow and weaken the target */
		CRUSHING,
		/** flat bonus damage */
		BALLISTIC,
		/** block drops go straight to the inventory */
		MAGNETIC,
		/** extra knockback */
		DENSE
	}

	public static class ToolStats {
		public final NTMMaterial mat;
		public final int id;
		public final int harvestLevel;
		public final int durability;
		/** mining speed x100, as Tinkers wants it */
		public final int speed;
		public final int attack;
		public final float handle;
		public final int reinforced;
		public final float stonebound;
		public final Trait trait;
		/** smeltery melting temperature, lava fuel heats to 1300 */
		public final int temperature;

		public ToolStats(NTMMaterial mat, int offset, int harvestLevel, int durability, int speed, int attack, float handle, int reinforced, float stonebound, Trait trait, int temperature) {
			this.mat = mat;
			this.id = ID_BASE + offset;
			this.harvestLevel = harvestLevel;
			this.durability = durability;
			this.speed = speed;
			this.attack = attack;
			this.handle = handle;
			this.reinforced = reinforced;
			this.stonebound = stonebound;
			this.trait = trait;
			this.temperature = temperature;
		}
	}

	private static void add(NTMMaterial mat, int offset, int harvest, int durability, int speed, int attack, float handle, int reinforced, float stonebound, Trait trait, int temperature) {
		ToolStats stats = new ToolStats(mat, offset, harvest, durability, speed, attack, handle, reinforced, stonebound, trait, temperature);
		tools.add(stats);
		statsByMat.put(mat, stats);
	}

	private static boolean init = false;

	/** Has to run before anything iterates the NTM material list, i.e. at the very start of preInit. */
	public static void init() {
		if(init) return;
		init = true;

		MAT_ARDITE		= makeSmeltable(23_100, new DictFrame("Ardite"),		0xFFC34D, 0x5A1E00, 0xF97128).m();
		MAT_MANYULLYN	= makeSmeltable(23_101, new DictFrame("Manyullyn"),		0xD39BFF, 0x2E0A48, 0xA15CF8).m();
		MAT_ALUMITE		= makeSmeltable(23_102, new DictFrame("Alumite"),		0xFFC4F7, 0x5E2B60, 0xE57EF3).m();
		MAT_ALUBRASS	= makeSmeltable(23_103, new DictFrame("AluminumBrass", "AluminiumBrass"), 0xFFE58A, 0x6D4C12, 0xECC54B).m();

		//		mat				id	harvest	dur		speed	atk	handle	reinf	stone	trait					temp
		add(MAT_TITANIUM,		0,	3,		560,	800,	3,	1.40F,	1,		0F,		Trait.NONE,				800);
		add(MAT_TUNGSTEN,		1,	4,		900,	650,	4,	1.00F,	2,		0F,		Trait.DENSE,			1100);
		add(MAT_DESH,			2,	4,		1350,	1250,	3,	1.50F,	2,		0F,		Trait.STURDY,			900);
		add(MAT_SATURN,			3,	5,		1600,	1500,	4,	1.70F,	2,		0F,		Trait.SELF_FORGING,		1000);
		add(MAT_FERRO,			4,	4,		1100,	1000,	5,	1.20F,	2,		0F,		Trait.CRUSHING,			900);
		add(MAT_STAR,			5,	5,		2200,	1700,	4,	2.00F,	3,		0F,		Trait.STARLIT,			1100);
		add(MAT_SCHRABIDIUM,	6,	6,		3200,	2300,	6,	2.30F,	3,		0F,		Trait.RADIOACTIVE,		1200);
		add(MAT_CMB,			7,	6,		4500,	2000,	7,	1.80F,	3,		0F,		Trait.CRUSHING,			1250);
		add(MAT_TCALLOY,		8,	4,		1250,	1100,	3,	1.60F,	2,		0F,		Trait.STURDY,			850);
		add(MAT_CDALLOY,		9,	4,		1150,	1050,	3,	1.50F,	2,		0F,		Trait.NONE,				850);
		add(MAT_DURA,			10,	4,		1400,	950,	4,	1.40F,	3,		0F,		Trait.STURDY,			950);
		add(MAT_WEAPONSTEEL,	11,	4,		1100,	900,	5,	1.30F,	2,		0F,		Trait.BALLISTIC,		850);
		add(MAT_GUNMETAL,		12,	3,		700,	750,	3,	1.30F,	1,		0F,		Trait.BALLISTIC,		700);
		add(MAT_BBRONZE,		13,	3,		600,	850,	3,	1.25F,	1,		0F,		Trait.NONE,				650);
		add(MAT_ABRONZE,		14,	3,		650,	800,	3,	1.25F,	1,		0F,		Trait.NONE,				650);
		add(MAT_OSMIRIDIUM,		15,	6,		2800,	1900,	5,	2.10F,	3,		0F,		Trait.DENSE,			1250);
		add(MAT_MAGTUNG,		16,	5,		1500,	900,	5,	1.50F,	2,		0F,		Trait.MAGNETIC,			1100);
		add(MAT_ZIRCONIUM,		17,	3,		500,	900,	2,	1.20F,	0,		0F,		Trait.NONE,				800);
		add(MAT_BISMUTH,		18,	4,		300,	1600,	2,	0.60F,	0,		-0.5F,	Trait.NONE,				600);
		add(MAT_STAINLESS,		19,	4,		900,	950,	3,	1.40F,	2,		0F,		Trait.STURDY,			800);
		add(MAT_MINGRADE,		20,	1,		200,	550,	2,	1.20F,	0,		0F,		Trait.NONE,				550);
		add(MAT_TANTALIUM,		21,	4,		850,	900,	3,	1.30F,	2,		0F,		Trait.NONE,				1100);
		add(MAT_DNT,			22,	7,		6000,	2800,	8,	2.50F,	3,		0F,		Trait.DENSE,			1300);
	}

	/** The smeltery temperature for an NTM metal without tool stats */
	public static int getTemperature(NTMMaterial mat) {
		ToolStats stats = statsByMat.get(mat);
		if(stats != null) return stats.temperature;
		return 600;
	}

	public static Trait getTrait(int ticId) {
		NTMMaterial mat = matByTicId.get(ticId);
		if(mat == null) return Trait.NONE;
		ToolStats stats = statsByMat.get(mat);
		return stats != null ? stats.trait : Trait.NONE;
	}

	public static void link(NTMMaterial mat, int ticId) {
		ticIdByMat.put(mat, ticId);
		matByTicId.put(ticId, mat);
	}

	public static NTMMaterial byName(String name) {
		return Mats.matByName.get(name);
	}
}
