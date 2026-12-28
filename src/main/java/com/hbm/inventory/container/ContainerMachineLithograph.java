package com.hbm.inventory.container;

import com.hbm.inventory.SlotCraftingOutput;
import com.hbm.inventory.SlotNonRetarded;
import com.hbm.inventory.SlotTakeOnly;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;

import net.minecraft.entity.player.InventoryPlayer;

/**
 * Same layout as the chemical plant (its GUI texture is the base of the lithograph's). Output row, left to right:
 * perfect, normal (intermediate layers and imprecise), damaged, scrap.
 */
public class ContainerMachineLithograph extends ContainerBase {

	public ContainerMachineLithograph(InventoryPlayer invPlayer, TileEntityMachineLithograph te) {
		super(invPlayer, te);

		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_BATTERY, 152, 81));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_BLUEPRINT, 35, 126));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_IN, 8, 99));
		this.addSlotToContainer(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_PERFECT, 62, 99));
		this.addSlotToContainer(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT, 80, 99));
		this.addSlotToContainer(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_DAMAGED, 98, 99));
		this.addSlotToContainer(new SlotCraftingOutput(invPlayer.player, te, TileEntityMachineLithograph.SLOT_OUT_SCRAP, 116, 99));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_UPGRADE_1, 152, 108));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_UPGRADE_2, 152, 126));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_COOLANT_IN_FILL, 8, 54));
		this.addSlotToContainer(new SlotTakeOnly(te, TileEntityMachineLithograph.SLOT_COOLANT_IN_EMPTY, 8, 72));
		this.addSlotToContainer(new SlotNonRetarded(te, TileEntityMachineLithograph.SLOT_COOLANT_OUT_FILL, 80, 54));
		this.addSlotToContainer(new SlotTakeOnly(te, TileEntityMachineLithograph.SLOT_COOLANT_OUT_EMPTY, 80, 72));

		this.playerInv(invPlayer, 8, 174);
	}
}
