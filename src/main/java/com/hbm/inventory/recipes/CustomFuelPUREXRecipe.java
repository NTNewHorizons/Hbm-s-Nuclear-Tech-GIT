package com.hbm.inventory.recipes;

import java.util.List;

import com.hbm.config.MachineConfig;
import com.hbm.items.machine.customfuel.CustomFuelMix;
import com.hbm.items.machine.customfuel.CustomFuelSpent;

import net.minecraft.item.ItemStack;

// PUREX recipe whose outputs are worked out from the spent fuel's actual mix, the listed outputs are only for display
public class CustomFuelPUREXRecipe extends PUREXRecipe {

	public static final String PREFIX = "purex.customfuel.";

	public CustomFuelPUREXRecipe(String name) {
		super(name);
	}

	// the recipes are always registered so client and server agree on the recipe list, the config only switches them off here
	public static List<ItemStack> getOutputs(ItemStack input) {
		if(!MachineConfig.customFuelPUREX()) return null;
		CustomFuelMix mix = CustomFuelMix.fromStack(input);
		return mix == null ? null : CustomFuelSpent.purexOutputs(mix);
	}
}
