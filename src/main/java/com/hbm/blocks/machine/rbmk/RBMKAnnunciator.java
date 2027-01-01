package com.hbm.blocks.machine.rbmk;

import com.hbm.items.tool.ItemRBMKTool;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKAnnunciator;

import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

public class RBMKAnnunciator extends RBMKMiniPanelBase {

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityRBMKAnnunciator();
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(player.isSneaking()) return false;
		if(player.getHeldItem() != null && player.getHeldItem().getItem() instanceof ItemRBMKTool) return false;
		if(!world.isRemote) ((TileEntityRBMKAnnunciator) world.getTileEntity(x, y, z)).acknowledgeAll();
		return true;
	}
}
