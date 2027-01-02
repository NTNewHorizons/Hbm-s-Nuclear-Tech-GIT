package com.hbm.tileentity.machine.rbmk;

import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.tileentity.TileEntityLoadedBase;
import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.tileentity.machine.TileEntityCondenser;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;
import com.hbm.util.EnumUtil;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;

/** For panels that are linked to a machine of the power plant or to a reactor */
public abstract class TileEntityRBMKLinkedPanel extends TileEntityRBMKPanelBase {

	public static enum PanelType {
		NONE, TURBINE, DRUM, PUMP, DEAERATOR, EMERGENCY, TOWER, REACTOR;

		public static PanelType fromTile(TileEntity tile) {
			if(tile instanceof TileEntityChungus) return TURBINE;
			if(tile instanceof TileEntitySteamDrum) return DRUM;
			if(tile instanceof TileEntityCirculationPump) return PUMP;
			if(tile instanceof TileEntityDeaerator) return DEAERATOR;
			if(tile instanceof TileEntityEmergencyTank) return EMERGENCY;
			if(tile instanceof TileEntityCondenser) return TOWER;
			if(tile instanceof TileEntityRBMKBase) return REACTOR;
			return NONE;
		}

		private TileEntityLoadedBase createMirror() {
			switch(this) {
			case TURBINE: return new TileEntityChungus();
			case DRUM: return new TileEntitySteamDrum();
			case PUMP: return new TileEntityCirculationPump();
			case DEAERATOR: return new TileEntityDeaerator();
			case EMERGENCY: return new TileEntityEmergencyTank();
			case TOWER: return new TileEntityCondenser();
			default: return null;
			}
		}
	}

	public boolean hasTarget;
	public int targetX;
	public int targetY;
	public int targetZ;

	public PanelType type = PanelType.NONE;
	/** Client side copy of the linked machine that receives the machine's own sync data, never part of the world */
	public TileEntityLoadedBase mirror;

	/** Only used for reactors, which don't have a single tile with all the data */
	public final ReactorState reactor = new ReactorState();

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;
		TileEntityLoadedBase target = getTarget();
		if(target instanceof TileEntityRBMKBase) reactor.update(worldObj, targetX, targetY, targetZ);
		this.updateServer(target);
		this.networkPackNT(50);
	}

	protected void updateServer(TileEntityLoadedBase target) { }

	public void setTarget(int x, int y, int z) {
		this.hasTarget = true;
		this.targetX = x;
		this.targetY = y;
		this.targetZ = z;
		this.markDirty();
	}

	protected TileEntityLoadedBase getTarget() {
		if(!hasTarget || !worldObj.blockExists(targetX, targetY, targetZ)) return null;
		TileEntity tile = worldObj.getTileEntity(targetX, targetY, targetZ);
		return PanelType.fromTile(tile) != PanelType.NONE && !tile.isInvalid() ? (TileEntityLoadedBase) tile : null;
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		TileEntityLoadedBase target = getTarget();
		buf.writeBoolean(hasTarget);
		buf.writeByte(PanelType.fromTile(target).ordinal());
		if(target instanceof TileEntityRBMKBase) reactor.serialize(buf);
		else if(target instanceof TileEntityCondenser) {
			// powered condensers add their own data, which the plain mirror can't read
			FluidTank[] tanks = ((TileEntityCondenser) target).tanks;
			tanks[0].serialize(buf);
			tanks[1].serialize(buf);
		} else if(target != null) target.serialize(buf);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		this.hasTarget = buf.readBoolean();
		PanelType type = EnumUtil.grabEnumSafely(PanelType.class, buf.readByte());

		if(type != this.type) {
			this.type = type;
			this.mirror = type.createMirror();
			if(mirror != null) mirror.setWorldObj(worldObj);
		}
		if(type == PanelType.REACTOR) reactor.deserialize(buf);
		else if(mirror instanceof TileEntityCondenser) {
			for(FluidTank tank : ((TileEntityCondenser) mirror).tanks) tank.deserialize(buf);
		} else if(mirror != null) mirror.deserialize(buf);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.hasTarget = nbt.getBoolean("hasTarget");
		this.targetX = nbt.getInteger("tX");
		this.targetY = nbt.getInteger("tY");
		this.targetZ = nbt.getInteger("tZ");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setBoolean("hasTarget", hasTarget);
		nbt.setInteger("tX", targetX);
		nbt.setInteger("tY", targetY);
		nbt.setInteger("tZ", targetZ);
	}
}
