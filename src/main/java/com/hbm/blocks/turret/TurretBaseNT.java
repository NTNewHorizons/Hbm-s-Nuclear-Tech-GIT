package com.hbm.blocks.turret;

import com.hbm.blocks.BlockDummyable;
import com.hbm.tileentity.turret.TileEntityTurretBaseNT;

import net.minecraft.block.material.Material;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public abstract class TurretBaseNT extends BlockDummyable {

	public TurretBaseNT(Material mat) {
		super(mat);
	}

	@Override
	public int[] getDimensions() {
		return new int[] { 0, 0, 1, 0, 1, 0 };
	}

	@Override
	public int getOffset() {
		return 0;
	}
	@Override
	public int[][] getAllPorts(ForgeDirection dir) {
		return rotatePorts(new int[][] {
			{1, 0, 0, ForgeDirection.SOUTH.ordinal()},
			{0, 0, 0, ForgeDirection.SOUTH.ordinal()},
			{0, 0, -1, ForgeDirection.NORTH.ordinal()},
			{1, 0, -1, ForgeDirection.NORTH.ordinal()},
			{1, 0, 0, ForgeDirection.EAST.ordinal()},
			{1, 0, -1, ForgeDirection.EAST.ordinal()},
			{0, 0, 0, ForgeDirection.WEST.ordinal()},
			{0, 0, -1, ForgeDirection.WEST.ordinal()}
		}, dir);
	}

	@Override
	public double[][] getAABBExtras(ForgeDirection placedSide) {
		if(placedSide == ForgeDirection.DOWN) {
			return new double[][] { { 0.5, -1.25, 0.25, -1.25, 1.25, -0.25 } };
		}
		return new double[][] { { 2.25, 0.5, 0.25, -1.25, 1.25, -0.25 } };
	}

	@Override
	public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase player, ItemStack stack) {
		// meta holds the clicked face until super builds the multiblock
		boolean upsideDown = world.getBlockMetadata(x, y, z) == ForgeDirection.DOWN.ordinal();
		super.onBlockPlacedBy(world, x, y, z, player, stack);

		if(!upsideDown || world.isRemote) return;

		// offset is 0, so the core is always at (x, y, z)
		TileEntity tile = world.getTileEntity(x, y, z);
		if(tile instanceof TileEntityTurretBaseNT) {
			TileEntityTurretBaseNT turret = (TileEntityTurretBaseNT) tile;
			turret.upsideDown = true;
			turret.markChanged();
			world.markBlockForUpdate(x, y, z);
		}
	}

	protected boolean isUpsideDown(IBlockAccess world, int x, int y, int z) {
		// walk metadata directly instead of findCore() to stay thread-safe during collision/raytrace
		for(int i = 0; i < 4; i++) {
			if(world.getBlock(x, y, z) != this) return false;
			int meta = world.getBlockMetadata(x, y, z);
			if(meta >= extra) meta -= extra;
			ForgeDirection dir = ForgeDirection.getOrientation(meta);
			if(dir == ForgeDirection.UNKNOWN) {
				TileEntity tile = world.getTileEntity(x, y, z);
				return tile instanceof TileEntityTurretBaseNT && ((TileEntityTurretBaseNT) tile).isUpsideDown();
			}
			ForgeDirection step = dir.getOpposite();
			x += step.offsetX;
			y += step.offsetY;
			z += step.offsetZ;
		}
		return false;
	}

	@Override
	public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {
		float minY = this.isUpsideDown(world, x, y, z) ? 0.5F : 0.0F;
		this.setBlockBounds(0.0F, minY, 0.0F, 1.0F, minY + 0.5F, 1.0F);
	}

	@Override
	public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
		float minY = this.isUpsideDown(world, x, y, z) ? 0.5F : 0.0F;
		return AxisAlignedBB.getBoundingBox(x, y + minY, z, x + 1.0F, y + minY + 0.5F, z + 1.0F);
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		return this.standardOpenBehavior(world, x, y, z, player, 0);
	}
}
