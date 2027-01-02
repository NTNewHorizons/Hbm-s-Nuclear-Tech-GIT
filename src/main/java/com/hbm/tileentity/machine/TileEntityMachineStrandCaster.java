package com.hbm.tileentity.machine;

import api.hbm.block.ICrucibleAcceptor;
import api.hbm.fluidmk2.IFluidStandardTransceiverMK2;

import com.hbm.blocks.BlockDummyable;
import com.hbm.inventory.container.ContainerMachineStrandCaster;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.inventory.gui.GUIMachineStrandCaster;
import com.hbm.inventory.material.Mats;
import com.hbm.items.ModItems;
import com.hbm.items.machine.ItemMold;
import com.hbm.items.machine.ItemScraps;
import com.hbm.tileentity.IGUIProvider;
import com.hbm.tileentity.TilePort.PortDef;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.item.EntityItem;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.inventory.Container;
import net.minecraft.inventory.IInventory;
import net.minecraft.inventory.ISidedInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

//god thank you bob for this base class
public class TileEntityMachineStrandCaster extends TileEntityFoundryCastingBase implements IGUIProvider, ICrucibleAcceptor, ISidedInventory, IFluidStandardTransceiverMK2, IInventory {

	public FluidTank water;
	public FluidTank steam;
	private static final int IDLE_FLUSH_TICKS = 200;
	private int idleTicks = 0;

	public String getName() {
		return "container.machineStrandCaster";
	}

	@Override
	public String getInventoryName() {
		return getName();
	}

	public TileEntityMachineStrandCaster() {
		super(7);
		water = new FluidTank(Fluids.WATER, 64_000);
		steam = new FluidTank(Fluids.SPENTSTEAM, 64_000);
	}

	@Override
	public void updateEntity() {

		if(!worldObj.isRemote) {

			this.setupFluidPorts(getPorts());
			this.updatePortFIFO();

			// In case of overfill problems, spit out the excess as scrap
			if(amount > getCapacity()) {
				if(type != null) {
					ItemStack scrap = ItemScraps.create(new Mats.MaterialStack(type, amount - getCapacity()));
					EntityItem item = new EntityItem(worldObj, xCoord + 0.5, yCoord + 2, zCoord + 0.5, scrap);
					worldObj.spawnEntityInWorld(item);
				}
				this.amount = this.getCapacity();
			}

			if(this.amount <= 0) {
				this.amount = 0;
				this.type = null;
				this.idleTicks = 0;
			} else if(this.idleTicks < IDLE_FLUSH_TICKS) {
				this.idleTicks++;
			}

			ItemMold.Mold mold = this.getInstalledMold();
			int moldsToCast = maxProcessable();

			// Makes it flush the buffers after 10 seconds of inactivity, or when they're full
			if(moldsToCast > 0 && mold != null && (moldsToCast >= 9 || this.amount >= mold.getCost() * 9 || this.idleTicks >= IDLE_FLUSH_TICKS)) {

				ItemStack out = mold.getOutput(type);
				this.amount -= moldsToCast * mold.getCost();
				if(this.amount <= 0) {
					this.amount = 0;
					this.type = null;
				}

				int remaining = out.stackSize * moldsToCast;
				final int maxStackSize = out.getMaxStackSize();

				for(int i = 1; i < 7; i++) {
					if(remaining <= 0) {
						break;
					}

					if(slots[i] == null) {
						slots[i] = out.copy();
						slots[i].stackSize = 0;
					}

					if(slots[i].isItemEqual(out) && ItemStack.areItemStackTagsEqual(slots[i], out)) {
						int toDeposit = Math.min(remaining, maxStackSize - slots[i].stackSize);
						if(toDeposit > 0) {
							slots[i].stackSize += toDeposit;
							remaining -= toDeposit;
						}
					}
				}

				markChanged();

				int waterUsed = getWaterRequired() * moldsToCast;
				water.setFill(water.getFill() - waterUsed);
				steam.setFill(steam.getFill() + waterUsed);

				this.idleTicks = 0;
			}

			if(this.lastType != this.type || this.lastAmount != this.amount) {
				worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
				this.lastType = this.type;
				this.lastAmount = this.amount;
			}

			networkPackNT(150);
		}
	}

	private int maxProcessable() {
		ItemMold.Mold mold = this.getInstalledMold();
		if(type == null || mold == null) {
			return 0;
		}
		int cost = mold.getCost();
		if(cost <= 0) {
			return 0;
		}
		ItemStack out = mold.getOutput(type);
		if(out == null || out.stackSize <= 0) {
			return 0;
		}

		int freeSlots = 0;
		final int stackLimit = out.getMaxStackSize();

		for(int i = 1; i < 7; i++) {
			if(slots[i] == null) {
				freeSlots += stackLimit;
			} else if(slots[i].isItemEqual(out) && ItemStack.areItemStackTagsEqual(slots[i], out)) {
				freeSlots += Math.max(0, stackLimit - slots[i].stackSize);
			}
		}

		int waterReq = getWaterRequired();
		int moldsToCast = amount / cost;
		moldsToCast = Math.min(moldsToCast, freeSlots / out.stackSize);
		moldsToCast = Math.min(moldsToCast, water.getFill() / waterReq);
		moldsToCast = Math.min(moldsToCast, (steam.getMaxFill() - steam.getFill()) / waterReq);

		return Math.max(0, moldsToCast);
	}

	protected PortDef[] cachedPorts;

	public PortDef[] getPorts() {
		if(cachedPorts == null) {
			ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
			ForgeDirection rot = dir.getRotation(ForgeDirection.UP);
			
			cachedPorts = new PortDef[] {
					PortDef.make(xCoord + rot.offsetX * 1 - dir.offsetX, yCoord, zCoord + rot.offsetZ * 1 - dir.offsetZ, rot),
					PortDef.make(xCoord - dir.offsetX, yCoord, zCoord - dir.offsetZ, rot.getOpposite()),
					PortDef.make(xCoord + rot.offsetX * 1 - dir.offsetX * 5, yCoord, zCoord + rot.offsetZ * 1 - dir.offsetZ * 5, rot),
					PortDef.make(xCoord - dir.offsetX * 5, yCoord, zCoord - dir.offsetZ * 5, rot.getOpposite()),
			};
		}
		return cachedPorts;
	}

	public int[][] getMetalPourPos() {

		ForgeDirection dir = ForgeDirection.getOrientation(this.getBlockMetadata() - BlockDummyable.offset);
		ForgeDirection rot = dir.getRotation(ForgeDirection.UP);

		return new int[][] { new int[] { xCoord + rot.offsetX - dir.offsetX, yCoord + 2, zCoord + rot.offsetZ - dir.offsetZ }, new int[] { xCoord - dir.offsetX, yCoord + 2, zCoord - dir.offsetZ }, new int[] { xCoord + rot.offsetX, yCoord + 2, zCoord + rot.offsetZ }, new int[] { xCoord, yCoord + 2, zCoord } };
	}

	@Override
	public ItemMold.Mold getInstalledMold() {
		if(slots[0] == null)
			return null;

		if(slots[0].getItem() == ModItems.mold) {
			return ((ItemMold) slots[0].getItem()).getMold(slots[0]);
		}

		return null;
	}

	@Override
	public int getMoldSize() {
		ItemMold.Mold mold = getInstalledMold();
		return mold != null ? mold.size : 0;
	}

	@Override
	public boolean canAcceptPartialPour(World world, int x, int y, int z, double dX, double dY, double dZ, ForgeDirection side, Mats.MaterialStack stack) {

		if(side != ForgeDirection.UP)
			return false;
		for(int[] pos : getMetalPourPos()) {
			if(pos[0] == x && pos[1] == y && pos[2] == z) {
				return this.standardCheck(world, x, y, z, side, stack);
			}
		}
		return false;

	}

	@Override
	public boolean standardCheck(World world, int x, int y, int z, ForgeDirection side, Mats.MaterialStack stack) {
		if(this.type != null && this.type != stack.material && this.amount > 0)
			return false;
		ItemMold.Mold mold = this.getInstalledMold();
		if(mold == null || mold.getOutput(stack.material) == null)
			return false;
		int limit = mold.getCost() * 9;
		return this.amount < limit;
	}

	@Override
	public int getCapacity() {
		ItemMold.Mold mold = this.getInstalledMold();
		return mold == null ? 50000 : mold.getCost() * 10;
	}

	private int getWaterRequired() {
		return getInstalledMold() != null ? 5 * getInstalledMold().getCost() : 50;
	}

	@Override
	public Mats.MaterialStack standardAdd(World world, int x, int y, int z, ForgeDirection side, Mats.MaterialStack stack) {
		if(stack.amount <= 0) {
			return null;
		}
		ItemMold.Mold mold = this.getInstalledMold();
		int limit = mold != null ? mold.getCost() * 9 : this.getCapacity();
		if(this.amount >= limit) {
			return stack;
		}

		this.type = stack.material;
		this.idleTicks = 0;

		if(stack.amount + this.amount <= limit) {
			this.amount += stack.amount;
			return null;
		}

		int required = limit - this.amount;
		this.amount = limit;

		stack.amount -= required;

		return stack;
	}

	@Override
	public FluidTank[] getSendingTanks() {
		return new FluidTank[] { steam };
	}

	@Override
	public FluidTank[] getReceivingTanks() {
		return new FluidTank[] { water };
	}

	@Override
	public FluidTank[] getAllTanks() {
		return new FluidTank[] { water, steam };
	}

	@Override
	public Container provideContainer(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new ContainerMachineStrandCaster(player.inventory, this);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public Object provideGUI(int ID, EntityPlayer player, World world, int x, int y, int z) {
		return new GUIMachineStrandCaster(player.inventory, this);
	}

	@Override
	public void serialize(ByteBuf buf) {
		water.serialize(buf);
		steam.serialize(buf);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		water.deserialize(buf);
		steam.deserialize(buf);
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		water.writeToNBT(nbt, "w");
		steam.writeToNBT(nbt, "s");
		nbt.setInteger("idleTicks", idleTicks);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		water.readFromNBT(nbt, "w");
		steam.readFromNBT(nbt, "s");
		idleTicks = nbt.getInteger("idleTicks");
	}

	@Override
	public boolean isItemValidForSlot(int i, ItemStack stack) {
		if(i == 0)
			return stack != null && stack.getItem() == ModItems.mold;
		return false;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared() {
		return 65536.0D;
	}

	@Override
	public int[] getAccessibleSlotsFromSide(int meta) {
		return new int[] { 1, 2, 3, 4, 5, 6 };
	}

	public void markChanged() {
		this.worldObj.markTileEntityChunkModified(this.xCoord, this.yCoord, this.zCoord, this);
	}

	@Override
	public boolean isUseableByPlayer(EntityPlayer player) {
		if(worldObj.getTileEntity(xCoord, yCoord, zCoord) != this) {
			return false;
		} else {
			return player.getDistanceSq(xCoord + 0.5D, yCoord + 0.5D, zCoord + 0.5D) <= 128;
		}
	}

	@Override
	public boolean canInsertItem(int slot, ItemStack itemStack, int side) {
		return this.isItemValidForSlot(slot, itemStack);
	}

	@Override
	public boolean canExtractItem(int slot, ItemStack itemStack, int side) {
		return !this.isItemValidForSlot(slot, itemStack);
	}

	AxisAlignedBB bb = null;

	@Override
	public AxisAlignedBB getRenderBoundingBox() {

		if(bb == null) {
			bb = AxisAlignedBB.getBoundingBox(xCoord - 7, yCoord, zCoord - 7, xCoord + 7, yCoord + 3, zCoord + 7);
		}
		return bb;
	}
}
