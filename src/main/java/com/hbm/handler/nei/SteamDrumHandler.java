package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.util.Tuple.Pair;
import net.minecraft.item.ItemStack;

public class SteamDrumHandler extends NEIUniversalHandler {

	public SteamDrumHandler() {
		super(ModBlocks.machine_steam_drum.getLocalizedName(), ModBlocks.machine_steam_drum, generateRecipes());
	}

	@Override
	public String getKey() {
		return "ntmSteamDrum";
	}

	public static List<Pair<Object, Object>> generateRecipes() {
		List<Pair<Object, Object>> recipes = new ArrayList<>();
		for(SteamGrade grade : SteamGrade.values()) {
			int dry = (int) Math.round(1_000 * SteamGrade.STEAM_SHARE);
			recipes.add(new Pair(ItemFluidIcon.make(grade.mix(), 1_000), new ItemStack[] {
					ItemFluidIcon.make(grade.steam(), (int) Math.round(dry * grade.perWater)),
					ItemFluidIcon.make(Fluids.WATER, 1_000 - dry) }));
		}
		recipes.add(new Pair(ItemFluidIcon.make(Fluids.FEEDWATER, 1_000), ItemFluidIcon.make(Fluids.WATER, 1_000)));
		return recipes;
	}
}
