package com.hbm.blocks.machine.rbmk;

import com.hbm.items.tool.ItemRBMKTool;
import com.hbm.main.MainRegistry;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKPlantPanel;

import cpw.mods.fml.common.network.internal.FMLNetworkHandler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

public class RBMKPlantPanel extends RBMKMiniPanelBase {

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityRBMKPlantPanel();
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(player.isSneaking()) return false;
		if(player.getHeldItem() != null && player.getHeldItem().getItem() instanceof ItemRBMKTool) return false;

		TileEntityRBMKPlantPanel panel = (TileEntityRBMKPlantPanel) world.getTileEntity(x, y, z);
		if(!world.isRemote) panel.onUse();
		else if(panel.hasGUI()) FMLNetworkHandler.openGui(player, MainRegistry.instance, 0, world, x, y, z);
		return true;
	}
}
