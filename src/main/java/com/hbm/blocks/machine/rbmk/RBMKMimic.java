package com.hbm.blocks.machine.rbmk;

import com.hbm.tileentity.machine.rbmk.TileEntityRBMKMimic;

import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

public class RBMKMimic extends RBMKMiniPanelBase {

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityRBMKMimic();
	}

	@Override
	public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase player, ItemStack stack) {
		super.onBlockPlacedBy(world, x, y, z, player, stack);
		if(world.isRemote) return;

		// continues the line it was placed next to
		TileEntityRBMKMimic tile = (TileEntityRBMKMimic) world.getTileEntity(x, y, z);
		for(int[] dir : new int[][] { {-1, 0}, {1, 0}, {0, 1}, {0, -1} }) {
			TileEntityRBMKMimic neighbor = tile.getNeighbor(dir[0], dir[1]);
			if(neighbor == null || neighbor.hasTarget) continue;
			tile.setColor(neighbor.color);
			return;
		}
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(player.getHeldItem() != null) return false;
		if(world.isRemote) return true;

		TileEntityRBMKMimic tile = (TileEntityRBMKMimic) world.getTileEntity(x, y, z);
		if(tile.hasTarget) {
			if(player.isSneaking()) tile.unlink();
		} else {
			tile.cycleColor();
		}
		return true;
	}
}
