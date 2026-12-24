package com.hbm.blocks.turret;

import java.util.Random;

import com.hbm.tileentity.turret.TileEntityTurretSentryDamaged;

import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.item.Item;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.common.util.ForgeDirection;

public class TurretSentryDamaged extends BlockContainer {

	public TurretSentryDamaged() {
		super(Material.iron);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityTurretSentryDamaged();
	}

	// meta 1 = upside down
	@Override
	public int onBlockPlaced(World world, int x, int y, int z, int side, float hitX, float hitY, float hitZ, int meta) {
		return side == ForgeDirection.DOWN.ordinal() ? 1 : 0;
	}

	@Override
	public int getRenderType() {
		return -1;
	}

	@Override
	public boolean isOpaqueCube() {
		return false;
	}

	@Override
	public boolean renderAsNormalBlock() {
		return false;
	}
	
	@Override
	public Item getItemDropped(int i, Random rand, int j) {
		return null;
	}
}
