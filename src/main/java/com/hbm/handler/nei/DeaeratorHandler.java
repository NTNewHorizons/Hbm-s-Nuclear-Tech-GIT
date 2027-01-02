package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.tileentity.machine.plant.SteamGrade;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;
import com.hbm.util.Tuple.Pair;
import net.minecraft.item.ItemStack;

public class DeaeratorHandler extends NEIUniversalHandler {

	public DeaeratorHandler() {
		super(ModBlocks.machine_deaerator.getLocalizedName(), ModBlocks.machine_deaerator, generateRecipes());
	}

	@Override
	public String getKey() {
		return "ntmDeaerator";
	}

	public static List<Pair<Object, Object>> generateRecipes() {
		List<Pair<Object, Object>> recipes = new ArrayList<>();
		for(SteamGrade grade : SteamGrade.values()) {
			recipes.add(new Pair(new ItemStack[] {
					ItemFluidIcon.make(Fluids.WATER, 100 * TileEntityDeaerator.WATER_PER_STEAM),
					ItemFluidIcon.make(grade.steam(), (int) Math.round(100 * grade.perWater)) },
					ItemFluidIcon.make(Fluids.FEEDWATER, 100 * TileEntityDeaerator.WATER_PER_STEAM + 100)));
		}
		return recipes;
	}
}
