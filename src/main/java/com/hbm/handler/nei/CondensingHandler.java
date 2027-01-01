package com.hbm.handler.nei;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.hbm.blocks.ModBlocks;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.machine.ItemFluidIcon;
import com.hbm.tileentity.machine.TileEntityTowerLarge;
import com.hbm.tileentity.machine.TileEntityTowerSmall;
import com.hbm.util.Tuple.Pair;

import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;

public class CondensingHandler extends NEIUniversalHandler {

	public CondensingHandler() {
		super("nei.condensing", new ItemStack[] { new ItemStack(ModBlocks.machine_condenser), new ItemStack(ModBlocks.machine_condenser_powered), new ItemStack(ModBlocks.machine_tower_small), new ItemStack(ModBlocks.machine_tower_large) }, new ArrayList());
		this.machineOverrides = new HashMap<>();
		addRecipe(1D, ModBlocks.machine_condenser, ModBlocks.machine_condenser_powered);
		addRecipe(TileEntityTowerSmall.waterReturnTS, ModBlocks.machine_tower_small);
		addRecipe(TileEntityTowerLarge.waterReturnTL, ModBlocks.machine_tower_large);
	}

	// towers lose some of the water, so every machine needs its own recipe
	private void addRecipe(double returnRate, Block... machines) {
		ItemStack input = ItemFluidIcon.make(Fluids.SPENTSTEAM, 1_000);
		List<ItemStack> stacks = new ArrayList<>();
		for(Block machine : machines) stacks.add(new ItemStack(machine));
		this.recipes.add(new Pair(input, ItemFluidIcon.make(Fluids.WATER, (int) Math.round(1_000 * returnRate))));
		this.machineOverrides.put(input, stacks);
	}

	@Override
	public String getKey() {
		return "ntmCondensing";
	}
}
