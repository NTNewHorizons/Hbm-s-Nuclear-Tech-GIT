package com.hbm.tileentity.machine.rbmk;

import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;

/** Piece of a wall diagram. Draws a line that connects to its neighbors, or a live symbol if it is linked to a machine. */
public class TileEntityRBMKMimic extends TileEntityRBMKLinkedPanel {

	public static final int COLORS = 6;

	/** Water, steam, mixture, low-pressure steam, feedwater, power */
	public int color;

	public void cycleColor() {
		this.setColor((color + 1) % COLORS);
	}

	public void setColor(int color) {
		this.color = MathHelper.clamp_int(color, 0, COLORS - 1);
		this.markDirty();
	}

	public void unlink() {
		this.hasTarget = false;
		this.markDirty();
	}

	/** Neighbor in the plane of the panel, seen from the front. Tables continue to the back instead of upwards */
	public TileEntityRBMKMimic getNeighbor(int right, int up) {
		int meta = this.getBlockMetadata();
		// direction the front side is facing
		int fX = meta == 5 ? 1 : meta == 4 ? -1 : 0, fZ = meta == 3 ? 1 : meta == 2 ? -1 : 0;
		int x = xCoord + right * fZ, y = yCoord, z = zCoord - right * fX;
		if(Math.abs(tilt) > 45) {
			int back = tilt > 0 ? -up : up;
			x += back * fX;
			z += back * fZ;
		} else {
			y += up;
		}
		if(!worldObj.blockExists(x, y, z)) return null;
		TileEntity tile = worldObj.getTileEntity(x, y, z);
		return tile instanceof TileEntityRBMKMimic && tile.getBlockMetadata() == meta ? (TileEntityRBMKMimic) tile : null;
	}

	/** Color of the line towards the neighbor, or -1 */
	public int getConnection(int right, int up) {
		TileEntityRBMKMimic neighbor = getNeighbor(right, up);
		if(neighbor == null || (hasTarget && neighbor.hasTarget)) return -1;
		if(hasTarget) return neighbor.color;
		return neighbor.hasTarget || neighbor.color == color ? color : -1;
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		buf.writeByte(color);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		this.color = buf.readByte();
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.color = MathHelper.clamp_int(nbt.getInteger("lineColor"), 0, COLORS - 1);
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setInteger("lineColor", color);
	}
}
