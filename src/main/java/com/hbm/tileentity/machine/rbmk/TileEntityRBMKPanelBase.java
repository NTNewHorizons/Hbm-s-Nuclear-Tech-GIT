package com.hbm.tileentity.machine.rbmk;

import com.hbm.interfaces.IControlReceiver;
import com.hbm.tileentity.TileEntityLoadedBase;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S35PacketUpdateTileEntity;
import net.minecraft.util.MathHelper;

/** Base for all control panels, holds the angle of the panel. Used directly by blank panels. */
public class TileEntityRBMKPanelBase extends TileEntityLoadedBase implements IControlReceiver {

	/** Degrees, 0 is a wall, 90 a table and -90 a ceiling */
	protected int tilt = 0;

	public int getTilt() {
		return tilt;
	}

	public void setTilt(int tilt) {
		tilt = MathHelper.clamp_int(tilt, -90, 90);
		if(this.tilt == tilt) return;
		this.tilt = tilt;
		this.markDirty();
		if(worldObj != null) worldObj.markBlockForUpdate(xCoord, yCoord, zCoord);
	}

	/** Returns true if the packet came from the angle GUI, which works the same for every panel */
	protected boolean receiveTilt(NBTTagCompound data) {
		if(!data.hasKey("panelTilt")) return false;
		this.setTilt(data.getInteger("panelTilt"));
		return true;
	}

	@Override
	public boolean canUpdate() {
		return this.getClass() != TileEntityRBMKPanelBase.class;
	}

	@Override
	public boolean hasPermission(EntityPlayer player) {
		return player.getDistanceSq(xCoord + 0.5, yCoord + 0.5, zCoord + 0.5) < 15 * 15;
	}

	@Override
	public void receiveControl(EntityPlayer player, NBTTagCompound data) {
		this.receiveTilt(data);
	}

	@Override
	public Packet getDescriptionPacket() {
		NBTTagCompound nbt = new NBTTagCompound();
		nbt.setInteger("panelTilt", tilt);
		return new S35PacketUpdateTileEntity(xCoord, yCoord, zCoord, 0, nbt);
	}

	@Override
	public void onDataPacket(NetworkManager net, S35PacketUpdateTileEntity packet) {
		this.tilt = packet.func_148857_g().getInteger("panelTilt");
		worldObj.markBlockRangeForRenderUpdate(xCoord, yCoord, zCoord, xCoord, yCoord, zCoord);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.tilt = nbt.getInteger("panelTilt");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setInteger("panelTilt", tilt);
	}
}
