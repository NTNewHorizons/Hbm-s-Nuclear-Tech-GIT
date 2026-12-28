package com.hbm.inventory.container;

import java.util.ArrayList;
import java.util.List;

import com.hbm.inventory.RecipesCommon.AStack;
import com.hbm.inventory.SlotCraftingOutput;
import com.hbm.inventory.SlotNonRetarded;
import com.hbm.inventory.SlotUpgrade;
import com.hbm.inventory.recipes.SolderingRecipes;
import com.hbm.inventory.recipes.SolderingRecipes.SolderingRecipe;
import com.hbm.items.ModItems;
import com.hbm.items.machine.IItemFluidIdentifier;
import com.hbm.items.machine.ItemMachineUpgrade;
import com.hbm.tileentity.machine.TileEntityMachineSolderingStation;

import api.hbm.energymk2.IBatteryItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

public class ContainerMachineSolderingStation extends ContainerValidated {
	
	private TileEntityMachineSolderingStation solderer;

	public ContainerMachineSolderingStation(InventoryPlayer playerInv, TileEntityMachineSolderingStation tile) {
		solderer = tile;
		
		//Inputs
		for(int i = 0; i < 2; i++) for(int j = 0; j < 3; j++) this.addSlotToContainer(new SlotNonRetarded(tile, i * 3 + j, 17 + j * 18, 18 + i * 18));
		//Output
		this.addSlotToContainer(new SlotCraftingOutput(playerInv.player, tile, 6, 107, 27));
		//Battery
		this.addSlotToContainer(new Slot(tile, 7, 152, 72));
		//Fluid ID
		this.addSlotToContainer(new Slot(tile, 8, 17, 63));
		//Upgrades
		this.addSlotToContainer(new SlotUpgrade(tile, 9, 89, 63));
		this.addSlotToContainer(new SlotUpgrade(tile, 10, 107, 63));

		for(int i = 0; i < 3; i++) {
			for(int j = 0; j < 9; j++) {
				this.addSlotToContainer(new Slot(playerInv, j + i * 9 + 9, 8 + j * 18, 122 + i * 18));
			}
		}

		for(int i = 0; i < 9; i++) {
			this.addSlotToContainer(new Slot(playerInv, i, 8 + i * 18, 180));
		}
	}

	@Override
	public ItemStack transferStackInSlot(EntityPlayer player, int index) {
		ItemStack rStack = null;
		Slot slot = (Slot) this.inventorySlots.get(index);

		if(slot != null && slot.getHasStack()) {
			ItemStack stack = slot.getStack();
			rStack = stack.copy();

			if(index <= 10) {
				if(!this.mergeItemStack(stack, 11, this.inventorySlots.size(), true)) {
					return null;
				}
			} else {
				
				if(rStack.getItem() instanceof IBatteryItem || rStack.getItem() == ModItems.battery_creative) {
					if(!this.mergeItemStack(stack, 7, 8, false)) return null;
				} else if(rStack.getItem() instanceof IItemFluidIdentifier) {
					if(!this.mergeItemStack(stack, 8, 9, false)) return null;
				} else if(rStack.getItem() instanceof ItemMachineUpgrade ) {
					if(!this.mergeItemStack(stack, 9, 11, false)) return null;
				} else {
					int[] group = groupFor(stack);
					if(group == null || !this.mergeItemStack(stack, group[0], group[1], false)) return null;
				}
			}

			if(stack.stackSize == 0) {
				slot.putStack((ItemStack) null);
			} else {
				slot.onSlotChanged();
			}
		}

		return rStack;
	}

	private static final int[][] GROUPS = {{0, 3}, {3, 5}, {5, 6}};

	/**
	 * The slot group (from, to) an item goes in. Some chips are a topping in one recipe and a PCB in another: then the
	 * group where the same item already is wins, otherwise the one a recipe fits with what is already in the machine.
	 */
	private int[] groupFor(ItemStack stack) {
		List<Integer> candidates = new ArrayList<>();
		AStack[][] lists = {SolderingRecipes.toppings.toArray(new AStack[0]), SolderingRecipes.pcb.toArray(new AStack[0]), SolderingRecipes.solder.toArray(new AStack[0])};
		for(int g = 0; g < 3; g++) for(AStack t : lists[g]) if(t.matchesRecipe(stack, true)) { candidates.add(g); break; }
		if(candidates.isEmpty()) return null;
		if(candidates.size() == 1) return GROUPS[candidates.get(0)];
		for(int g : candidates) for(int i = GROUPS[g][0]; i < GROUPS[g][1]; i++) {
			ItemStack in = solderer.getStackInSlot(i);
			if(in != null && in.getItem() == stack.getItem() && in.getItemDamage() == stack.getItemDamage()) return GROUPS[g];
		}
		for(int g : candidates) if(fitsARecipe(stack, g)) return GROUPS[g];
		return GROUPS[candidates.get(0)];
	}

	/** Is there a recipe that takes this item in group g together with everything already in the machine? */
	private boolean fitsARecipe(ItemStack stack, int g) {
		for(SolderingRecipe recipe : SolderingRecipes.recipes) {
			AStack[][] groups = {recipe.toppings, recipe.pcb, recipe.solder};
			if(!contains(groups[g], stack)) continue;
			boolean fits = true;
			for(int other = 0; other < 3 && fits; other++) for(int i = GROUPS[other][0]; i < GROUPS[other][1]; i++) {
				ItemStack in = solderer.getStackInSlot(i);
				if(in != null && !contains(groups[other], in)) { fits = false; break; }
			}
			if(fits) return true;
		}
		return false;
	}

	private static boolean contains(AStack[] list, ItemStack stack) {
		for(AStack a : list) if(a.matchesRecipe(stack, true)) return true;
		return false;
	}

	@Override
	public boolean canInteractWith(EntityPlayer player) {
		return solderer.isUseableByPlayer(player);
	}
}
