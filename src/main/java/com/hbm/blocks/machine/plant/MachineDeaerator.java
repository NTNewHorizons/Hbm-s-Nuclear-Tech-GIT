package com.hbm.blocks.machine.plant;

import com.hbm.tileentity.TileEntityProxyCombo;
import com.hbm.tileentity.machine.plant.IPlantMachine.PlantPort;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;

import net.minecraft.block.material.Material;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public class MachineDeaerator extends BlockPlantMachine {

	public MachineDeaerator(Material mat) {
		super(mat);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		if(meta >= 12) return new TileEntityDeaerator();
		if(meta >= 6) return new TileEntityProxyCombo().fluid();
		return null;
	}

	@Override public int[] getDimensions() { return new int[] {3, 0, 2, 2, 1, 1}; }
	@Override public int getOffset() { return 2; }

	@Override
	protected int[][] getPortLayout() {
		return new int[][] {
			{0, 0, -2, ForgeDirection.NORTH.ordinal(), PlantPort.IN.ordinal()},
			{1, 0, -1, ForgeDirection.EAST.ordinal(), PlantPort.IN.ordinal()},
			{-1, 0, -1, ForgeDirection.WEST.ordinal(), PlantPort.IN.ordinal()},
			{0, 0, 2, ForgeDirection.SOUTH.ordinal(), PlantPort.OUT.ordinal()},
			{1, 0, 1, ForgeDirection.EAST.ordinal(), PlantPort.OUT.ordinal()},
			{-1, 0, 1, ForgeDirection.WEST.ordinal(), PlantPort.OUT.ordinal()},
			{1, 3, -2, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 3, -2, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{1, 3, 2, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 3, 2, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()}
		};
	}
}
