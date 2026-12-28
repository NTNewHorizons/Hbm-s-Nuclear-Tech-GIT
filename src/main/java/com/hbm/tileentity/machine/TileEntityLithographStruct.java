package com.hbm.tileentity.machine;

import com.hbm.blocks.ModBlocks;
import com.hbm.blocks.machine.MachineLithograph;
import com.hbm.config.ElectronicsConfig;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;

public class TileEntityLithographStruct extends TileEntity {

	@Override
	public void updateEntity() {
		if(worldObj.isRemote || !ElectronicsConfig.photolithography) return;
		if(worldObj.getTotalWorldTime() % 10 != 0) return;
		((MachineLithograph) ModBlocks.machine_lithograph).assemble(worldObj, xCoord, yCoord, zCoord);
	}

	@Override
	public AxisAlignedBB getRenderBoundingBox() {
		return TileEntity.INFINITE_EXTENT_AABB;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public double getMaxRenderDistanceSquared() {
		return 65536.0D;
	}
}
