package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.trait.FT_Coolable;
import com.hbm.inventory.fluid.trait.FT_Coolable.CoolingType;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.util.Tuple.Pair;
import net.minecraft.item.ItemStack;

public class SteamTurbineHandler extends NEIUniversalHandler {

	public SteamTurbineHandler() {
		super("nei.steamTurbine", new ItemStack[] { new ItemStack(ModBlocks.machine_chungus), new ItemStack(ModBlocks.machine_industrial_turbine) }, generateRecipes());
	}

	@Override
	public String getKey() {
		return "ntmSteamTurbine";
	}

	public static List<Pair<Object, Object>> generateRecipes() {
		List<Pair<Object, Object>> recipes = new ArrayList<>();
		for(FluidType type : Fluids.getInNiceOrder()) {
			if(!type.hasTrait(FT_Coolable.class)) continue;
			FT_Coolable trait = type.getTrait(FT_Coolable.class);
			if(trait.getEfficiency(CoolingType.TURBINE) > 0) recipes.add(new Pair(ItemFluidIcon.make(type, trait.amountReq), ItemFluidIcon.make(trait.coolsTo, trait.amountProduced)));
		}
		return recipes;
	}
}
