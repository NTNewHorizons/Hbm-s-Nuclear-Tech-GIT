package com.hbm.inventory;

import com.hbm.handler.ae2.AE2CompatHandler;
import com.hbm.tileentity.TileEntityMachineBase;
import com.hbm.tileentity.TileEntityProxyBase;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.tileentity.network.TileEntityCraneInserter;
import com.hbm.util.InventoryUtil;
import com.hbm.util.fauxpointtwelve.DirPos;

import net.minecraft.block.BlockChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityDropper;
import net.minecraft.tileentity.TileEntityHopper;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * {@link com.hbm.util.InventoryUtil} doesn't check side restrictions and im not
 * touching it
 */
public class MachineExport {
	public static final int EXPORT_INTERVAL = 10;
	public static final int MAX_ITEMS_PER_EXPORT = 2;

	public static void export(TileEntityMachineBase machine) {
		World world = machine.getWorldObj();
		if (world == null || world.isRemote)
			return;

		int remaining = MAX_ITEMS_PER_EXPORT;
		for (PortDef port : machine.getItemOutputPorts()) {
			for (DirPos connection : port.portConnections) {
				remaining -= exportTo(machine, connection, remaining);
				if (remaining <= 0)
					return;
			}
		}
	}

	private static int exportTo(TileEntityMachineBase machine, DirPos connection, int maxItems) {
		World world = machine.getWorldObj();
		ForgeDirection direction = connection.getDir();
		int x = connection.getX();
		int y = connection.getY();
		int z = connection.getZ();
		if (!world.blockExists(x, y, z))
			return 0;

		TileEntity sourceTile = world.getTileEntity(x - direction.offsetX, y - direction.offsetY,
				z - direction.offsetZ);
		if (!isPartOf(sourceTile, machine))
			return 0;
		if (!(sourceTile instanceof ISidedInventory))
			return 0;

		TileEntity targetTile = world.getTileEntity(x, y, z);
		if (isPartOf(targetTile, machine) || feedsInto(targetTile, machine))
			return 0;
		IInventory target = null;
		if (targetTile instanceof IInventory) {
			target = (IInventory) targetTile;
			if (world.getBlock(x, y, z) instanceof BlockChest) {
				target = ((BlockChest) world.getBlock(x, y, z)).func_149951_m(world, x, y, z);
				if (target == null)
					return 0;
			}
		} else if (targetTile != null) {
			target = AE2CompatHandler.getPartInventory(targetTile, direction.getOpposite());
		}
		if (target == null)
			return 0;

		int remaining = maxItems;
		ISidedInventory source = (ISidedInventory) sourceTile;
		int side = direction.ordinal();
		for (int slot : source.getAccessibleSlotsFromSide(side)) {
			if (remaining <= 0)
				break;
			ItemStack stack = source.getStackInSlot(slot);
			if (stack == null || stack.stackSize <= 0 || !source.canExtractItem(slot, stack, side)
					|| !machine.canExportItem(slot, stack, side))
				continue;
			int transferred = insert(target, stack, direction.getOpposite().ordinal(), remaining);
			if (transferred > 0) {
				source.decrStackSize(slot, transferred);
				machine.markDirty();
				target.markDirty();
				if (target instanceof TileEntityProxyBase) {
					TileEntity core = ((TileEntityProxyBase) target).getTE();
					if (core != null && core != target)
						core.markDirty();
				}
				remaining -= transferred;
			}
		}
		return maxItems - remaining;
	}

	private static boolean isPartOf(TileEntity tile, TileEntityMachineBase machine) {
		return tile == machine
				|| tile instanceof TileEntityProxyBase && ((TileEntityProxyBase) tile).getTE() == machine;
	}

	private static boolean feedsInto(TileEntity tile, TileEntityMachineBase machine) {
		ForgeDirection output;
		if (tile instanceof TileEntityCraneInserter) {
			output = ((TileEntityCraneInserter) tile).getOutputSide();
		} else if (tile instanceof TileEntityHopper || tile instanceof TileEntityDropper) {
			// the 8 bit is the redstone state
			output = ForgeDirection.getOrientation(tile.getBlockMetadata() & 7);
		} else {
			return false;
		}

		int x = tile.xCoord + output.offsetX;
		int y = tile.yCoord + output.offsetY;
		int z = tile.zCoord + output.offsetZ;
		World world = machine.getWorldObj();
		return world.blockExists(x, y, z) && isPartOf(world.getTileEntity(x, y, z), machine);
	}

	static int insert(IInventory target, ItemStack stack, int side, int maxItems) {
		int toTransfer = Math.min(stack.stackSize, maxItems);
		if (toTransfer <= 0)
			return 0;

		ISidedInventory sided = target instanceof ISidedInventory ? (ISidedInventory) target : null;
		int[] slots;
		if (sided != null) {
			slots = sided.getAccessibleSlotsFromSide(side);
		} else {
			slots = new int[target.getSizeInventory()];
			for (int i = 0; i < slots.length; i++)
				slots[i] = i;
		}

		int remaining = toTransfer;
		for (int slot : slots) {
			if (!target.isItemValidForSlot(slot, stack) || sided != null && !sided.canInsertItem(slot, stack, side))
				continue;
			ItemStack existing = target.getStackInSlot(slot);
			if (existing != null && !InventoryUtil.doesStackDataMatch(existing, stack))
				continue;
			int limit = Math.min(target.getInventoryStackLimit(), stack.getMaxStackSize());
			int amount = Math.min(remaining, limit - (existing == null ? 0 : existing.stackSize));
			if (amount <= 0)
				continue;
			ItemStack inserted = stack.copy();
			inserted.stackSize = amount + (existing == null ? 0 : existing.stackSize);
			target.setInventorySlotContents(slot, inserted);
			remaining -= amount;
			if (remaining == 0)
				break;
		}
		return toTransfer - remaining;
	}
}
