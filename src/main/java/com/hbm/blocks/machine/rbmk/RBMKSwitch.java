package com.hbm.blocks.machine.rbmk;

import com.hbm.main.MainRegistry;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKSwitch;

import cpw.mods.fml.common.network.internal.FMLNetworkHandler;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;

public class RBMKSwitch extends RBMKMiniPanelBase {

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityRBMKSwitch();
	}

	@Override
	public boolean onScrew(World world, EntityPlayer player, int x, int y, int z, int side, float fX, float fY, float fZ, ToolType tool) {
		if(tool != ToolType.SCREWDRIVER) return super.onScrew(world, player, x, y, z, side, fX, fY, fZ, tool);
		if(world.isRemote) FMLNetworkHandler.openGui(player, MainRegistry.instance, 0, world, x, y, z);
		return true;
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		if(player.isSneaking()) return false;
		if(world.isRemote) return true;

		double[] hit = getPanelHit(world, x, y, z, player, hitX, hitY, hitZ);
		if(hit == null) return true;

		// pushes the lever up or down by one position
		TileEntityRBMKSwitch tile = (TileEntityRBMKSwitch) world.getTileEntity(x, y, z);
		tile.units[hit[0] > 0.5 ? 1 : 0].move(hit[1] > 0.5 ? 1 : -1);
		return true;
	}
}
