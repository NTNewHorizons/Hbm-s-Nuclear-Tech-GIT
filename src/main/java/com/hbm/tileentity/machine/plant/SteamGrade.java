package com.hbm.tileentity.machine.plant;

import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;

/** Conversion between the four steam grades, their steam-water mixtures and the amount of water they are made of */
public enum SteamGrade {

	STEAM(100D), DENSE(10D), SUPER(1D), ULTRA(0.1D);

	/** Share of the boiled mixture that is steam, the rest is water that returns to the reactor */
	public static final double STEAM_SHARE = 0.85D;

	/** mB of this steam made out of 1mB of water */
	public final double perWater;

	private SteamGrade(double perWater) {
		this.perWater = perWater;
	}

	public FluidType steam() {
		switch(this) {
		case DENSE: return Fluids.HOTSTEAM;
		case SUPER: return Fluids.SUPERHOTSTEAM;
		case ULTRA: return Fluids.ULTRAHOTSTEAM;
		default: return Fluids.STEAM;
		}
	}

	public FluidType mix() {
		switch(this) {
		case DENSE: return Fluids.HOTSTEAM_MIX;
		case SUPER: return Fluids.SUPERHOTSTEAM_MIX;
		case ULTRA: return Fluids.ULTRAHOTSTEAM_MIX;
		default: return Fluids.STEAM_MIX;
		}
	}

	public SteamGrade next() {
		return values()[(this.ordinal() + 1) % values().length];
	}

	/** Accepts both the steam and the mixture, returns null for any other fluid */
	public static SteamGrade fromFluid(FluidType type) {
		for(SteamGrade grade : values()) if(grade.steam() == type || grade.mix() == type) return grade;
		return null;
	}
}
