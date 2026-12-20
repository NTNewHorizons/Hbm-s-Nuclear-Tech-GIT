package com.hbm.inventory.container;

import com.hbm.inventory.FluidContainerRegistry;
import com.hbm.inventory.SlotCraftingOutput;
import com.hbm.inventory.SlotNonRetarded;
import com.hbm.inventory.SlotTakeOnly;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemMachineUpgrade;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;

import api.hbm.energymk2.IBatteryItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.InventoryPlayer;
import net.minecraft.inventory.Slot;
import net.minecraft.item.ItemStack;

/**
 * Same layout as the chemical plant (its GUI texture is the base of the lithograph's). Output row, left to right:
 * perfect, normal (intermediate layers and imprecise), damaged, scrap.
 */
public class ContainerMachineLithograph extends ContainerBase {

	private final TileEntityMachineLithograph litho;
	/** Number of machine slots in this container (the unused fluid identifier slot has none) */
	private int machineSlots;

	public ContainerMachineLithograph(InventoryPlayer invPlayer, TileEntityMachineLithograph te) {
		super(invPlayer, te);
		this.litho = te;

		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_BATTERY, 152, 81));
		// the photomask sits where the chemical plant has its blueprint
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_MASK, 35, 126));
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_IN, 8, 99));
		add(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_PERFECT, 62, 99));
		add(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT, 80, 99));
		add(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_DAMAGED, 98, 99));
		add(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_SCRAP, 116, 99));
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_UPGRADE_1, 152, 108));
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_UPGRADE_2, 152, 126));
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_COOLANT_IN_FILL, 8, 54));
		add(new SlotTakeOnly(te, TileEntityMachineLithograph.SLOT_COOLANT_IN_EMPTY, 8, 72));
		add(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_COOLANT_OUT_FILL, 80, 54));
		add(new SlotTakeOnly(te, TileEntityMachineLithograph.SLOT_COOLANT_OUT_EMPTY, 80, 72));

		this.playerInv(invPlayer, 8, 174);
	}

	private void add(Slot slot) {
		this.addSlotToContainer(slot);
		this.machineSlots++;
	}

	/** Container index of a machine slot, -1 if it is not shown */
	private int indexOf(int machineSlot) {
		for(int i = 0; i < machineSlots; i++) if(((Slot) this.inventorySlots.get(i)).getSlotIndex() == machineSlot) return i;
		return -1;
	}

	/** Shift click: every item goes to the one slot that is meant for it, nothing lands in a random slot */
	@Override
	public ItemStack transferStackInSlot(EntityPlayer player, int index) {
		Slot slot = (Slot) this.inventorySlots.get(index);
		if(slot == null || !slot.getHasStack()) return null;

		ItemStack stack = slot.getStack();
		ItemStack original = stack.copy();

		if(index < machineSlots) {
			SlotCraftingOutput.checkAchievements(player, stack);
			if(!this.mergeItemStack(stack, machineSlots, this.inventorySlots.size(), true)) return null;
		} else {
			int target = targetFor(stack);
			if(target < 0) return null;
			int to = target + 1;
			if(target == indexOf(TileEntityMachineLithograph.SLOT_UPGRADE_1)) to = target + 2; // both upgrade slots
			if(!this.mergeItemStack(stack, target, to, false)) return null;
		}

		if(stack.stackSize == 0) slot.putStack(null);
		else slot.onSlotChanged();
		slot.onPickupFromSlot(player, stack);
		return original;
	}

	private int targetFor(ItemStack stack) {
		if(stack.getItem() instanceof IBatteryItem || stack.getItem() == ModItems.battery_creative) return indexOf(TileEntityMachineLithograph.SLOT_BATTERY);
		if(stack.getItem() == ModItems.photomask) return indexOf(TileEntityMachineLithograph.SLOT_MASK);
		if(stack.getItem() instanceof ItemMachineUpgrade) return litho.isUpgradeValid(stack) ? indexOf(TileEntityMachineLithograph.SLOT_UPGRADE_1) : -1;
		if(TileEntityMachineLithograph.isExposable(stack)) return indexOf(TileEntityMachineLithograph.SLOT_IN);
		if(litho.isItemValidForSlot(TileEntityMachineLithograph.SLOT_COOLANT_IN_FILL, stack) && FluidContainerRegistry.getFluidType(stack) != Fluids.NONE) return indexOf(TileEntityMachineLithograph.SLOT_COOLANT_IN_FILL);
		if(litho.isItemValidForSlot(TileEntityMachineLithograph.SLOT_COOLANT_OUT_FILL, stack)) return indexOf(TileEntityMachineLithograph.SLOT_COOLANT_OUT_FILL);
		return -1;
	}
}
