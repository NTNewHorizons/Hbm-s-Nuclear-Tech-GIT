package com.hbm.handler.oc;

import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemCircuit.EnumCircuitType;
import com.hbm.util.ChipQuality;

import net.minecraft.inventory.InventoryCrafting;
import net.minecraft.item.ItemStack;
import net.minecraft.item.crafting.IRecipe;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.world.World;

/**
 * Shapeless: one perfect OC processor / APU / graphics card / memory + two tantalum capacitors -> the same part,
 * overclocked (+25% performance, +50% computer energy use while it is installed).
 */
public class RecipeOverclock implements IRecipe {

	public static final int CAPACITORS = 2;

	@Override
	public boolean matches(InventoryCrafting inv, World world) {
		return getCraftingResult(inv) != null;
	}

	@Override
	public ItemStack getCraftingResult(InventoryCrafting inv) {
		ItemStack part = null;
		int capacitors = 0;
		for(int i = 0; i < inv.getSizeInventory(); i++) {
			ItemStack stack = inv.getStackInSlot(i);
			if(stack == null) continue;
			if(stack.getItem() == ModItems.circuit && stack.getItemDamage() == EnumCircuitType.CAPACITOR_TANTALIUM.ordinal()) {
				capacitors++;
			} else if(part == null && OCQuality.canOverclock(stack)) {
				part = stack;
			} else {
				return null;
			}
		}
		if(part == null || capacitors != CAPACITORS) return null;
		ItemStack out = part.copy();
		out.stackSize = 1;
		if(out.stackTagCompound == null) out.stackTagCompound = new NBTTagCompound();
		out.stackTagCompound.setBoolean(ChipQuality.NBT_OVERCLOCK, true);
		return out;
	}

	@Override public int getRecipeSize() { return 1 + CAPACITORS; }
	@Override public ItemStack getRecipeOutput() { return null; }
}
