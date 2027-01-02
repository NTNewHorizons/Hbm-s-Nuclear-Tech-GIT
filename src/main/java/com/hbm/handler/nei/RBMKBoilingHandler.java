package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.util.Tuple.Pair;

public class RBMKBoilingHandler extends NEIUniversalHandler {

	public RBMKBoilingHandler() {
		super(ModBlocks.rbmk_boiler.getLocalizedName(), ModBlocks.rbmk_boiler, generateRecipes());
	}

	@Override
	public String getKey() {
		return "ntmRBMKBoiling";
	}

	public static List<Pair<Object, Object>> generateRecipes() {
		List<Pair<Object, Object>> recipes = new ArrayList<>();
		for(SteamGrade grade : SteamGrade.values()) recipes.add(new Pair(ItemFluidIcon.make(Fluids.WATER, 1_000, 1), ItemFluidIcon.make(grade.mix(), 1_000)));
		return recipes;
	}
}
