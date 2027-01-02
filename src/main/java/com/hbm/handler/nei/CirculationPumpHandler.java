package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.util.Tuple.Pair;
import net.minecraft.item.ItemStack;

public class CirculationPumpHandler extends NEIUniversalHandler {

	public CirculationPumpHandler() {
		super(ModBlocks.machine_circulation_pump.getLocalizedName(), new ItemStack[] { new ItemStack(ModBlocks.machine_circulation_pump), new ItemStack(ModBlocks.machine_emergency_tank) }, generateRecipes());
	}

	@Override
	public String getKey() {
		return "ntmCirculationPump";
	}

	public static List<Pair<Object, Object>> generateRecipes() {
		List<Pair<Object, Object>> recipes = new ArrayList<>();
		recipes.add(new Pair(ItemFluidIcon.make(Fluids.WATER, 1_000), ItemFluidIcon.make(Fluids.WATER, 1_000, 1)));
		return recipes;
	}
}
