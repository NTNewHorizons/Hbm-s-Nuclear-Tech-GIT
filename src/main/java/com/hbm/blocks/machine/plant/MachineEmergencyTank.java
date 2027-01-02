package com.hbm.blocks.machine.plant;

import com.hbm.tileentity.TileEntityProxyCombo;
import com.hbm.tileentity.machine.plant.IPlantMachine.PlantPort;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;

import net.minecraft.block.material.Material;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public class MachineEmergencyTank extends BlockPlantMachine {

	public MachineEmergencyTank(Material mat) {
		super(mat);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		if(meta >= 12) return new TileEntityEmergencyTank();
		if(meta >= 6) return new TileEntityProxyCombo().fluid();
		return null;
	}

	@Override public int[] getDimensions() { return new int[] {3, 0, 1, 1, 1, 1}; }
	@Override public int getOffset() { return 1; }

	@Override protected boolean usesRedstoneCache() { return true; }

	@Override
	protected int[][] getPortLayout() {
		return new int[][] {
			{0, 0, -1, ForgeDirection.NORTH.ordinal(), PlantPort.IN.ordinal()},
			{0, 3, 0, ForgeDirection.UP.ordinal(), PlantPort.IN.ordinal()},
			{0, 0, 1, ForgeDirection.SOUTH.ordinal(), PlantPort.OUT.ordinal()},
			{1, 0, 0, ForgeDirection.EAST.ordinal(), PlantPort.OUT.ordinal()},
			{-1, 0, 0, ForgeDirection.WEST.ordinal(), PlantPort.OUT.ordinal()},
			{1, 3, -1, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 3, -1, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{1, 3, 1, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()},
			{-1, 3, 1, ForgeDirection.UP.ordinal(), PlantPort.CONTROL.ordinal()}
		};
	}
}
