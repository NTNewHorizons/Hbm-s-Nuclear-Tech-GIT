package com.hbm.blocks.machine.plant;

import com.hbm.tileentity.TileEntityProxyCombo;
import com.hbm.tileentity.machine.plant.IPlantMachine.PlantPort;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;

import net.minecraft.block.material.Material;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public class MachineSteamDrum extends BlockPlantMachine {

	public MachineSteamDrum(Material mat) {
		super(mat);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		if(meta >= 12) return new TileEntitySteamDrum();
		if(meta >= 6) return new TileEntityProxyCombo().fluid();
		return null;
	}

	@Override public int[] getDimensions() { return new int[] {2, 0, 3, 3, 1, 1}; }
	@Override public int getOffset() { return 3; }

	@Override
	protected int[][] getPortLayout() {
		return new int[][] {
			{0, 0, -3, ForgeDirection.NORTH.ordinal(), PlantPort.IN.ordinal()},
			{1, 0, -2, ForgeDirection.EAST.ordinal(), PlantPort.IN.ordinal()},
			{-1, 0, -2, ForgeDirection.WEST.ordinal(), PlantPort.IN.ordinal()},
			{0, 0, 3, ForgeDirection.SOUTH.ordinal(), PlantPort.OUT.ordinal()},
			{1, 0, 2, ForgeDirection.EAST.ordinal(), PlantPort.OUT.ordinal()},
			{-1, 0, 2, ForgeDirection.WEST.ordinal(), PlantPort.OUT.ordinal()},
			{0, 2, 2, ForgeDirection.UP.ordinal(), PlantPort.OUT.ordinal()},
			{1, 2, -3, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 2, -3, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{1, 2, 3, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 2, 3, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()}
		};
	}
}
