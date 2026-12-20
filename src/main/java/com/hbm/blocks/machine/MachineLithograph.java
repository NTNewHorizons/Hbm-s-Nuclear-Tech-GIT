package com.hbm.blocks.machine;

import java.util.List;
import com.hbm.blocks.ModBlocks;
import com.hbm.tileentity.machine.TileEntityMultiblock;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import net.minecraft.util.IIcon;
import net.minecraft.client.renderer.texture.IIconRegister;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ILookOverlay;
import com.hbm.tileentity.TileEntityProxyCombo;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.block.IFELReceiverBlock;
import net.minecraft.block.material.Material;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent.Pre;
import net.minecraftforge.common.util.ForgeDirection;

/**
 * Photolithography machine: a box 3 wide, 3 tall and 9 long. The FEL beam enters the middle of a 3x3 end face
 * (one block above the ground, the same height the FEL fires at). Placeholder rendering: plain steel blocks.
 */
public class MachineLithograph extends BlockDummyable implements IFELReceiverBlock, ILookOverlay {

	public static final int HALF_LENGTH = 4;

	/** How far the core sits from the clicked block: the machine is placed with its near end there, not centred */
	private final int placeOffset;

	public MachineLithograph(Material mat) {
		this(mat, HALF_LENGTH);
	}

	private MachineLithograph(Material mat, int placeOffset) {
		super(mat);
		this.placeOffset = placeOffset;
	}

	private static MachineLithograph hologram;

	/** Same shape, centred on the clicked block: the hologram shown while holding the core block, which is the centre */
	@SideOnly(Side.CLIENT)
	public static MachineLithograph coreHologram() {
		if(hologram == null) hologram = new MachineLithograph(Material.iron, 0);
		return hologram;
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		if(meta >= 12) return new TileEntityMachineLithograph();
		if(meta >= 6) return new TileEntityProxyCombo().inventory().power().fluid();
		return null;
	}

	@Override public int[] getDimensions() { return new int[] {2, 0, HALF_LENGTH, HALF_LENGTH, 1, 1}; }
	@Override public int getOffset() { return placeOffset; }

	public static class Core extends BlockICFStruct {
		public Core() { super(Material.iron); }
		@Override public TileEntity createNewTileEntity(World world, int meta) { return new TileEntityMultiblock(); }
	}

	// One layout for the server check and the construction hologram.
	public static Block part(int side, int height, int along) {
		if(height == 0) return side == 0 && along == 0 ? ModBlocks.struct_lithograph_core : ModBlocks.block_steel;
		if(height == 1 && side == 0) return ModBlocks.glass_polarized;
		return ModBlocks.deco_steel;
	}

	/** Building materials (without the core), counted from part() so they always match the layout */
	public static ItemStack[] parts() {
		java.util.Map<Block, Integer> count = new java.util.LinkedHashMap<>();
		for(int h = 0; h < 3; h++) for(int a = -HALF_LENGTH; a <= HALF_LENGTH; a++) for(int s = -1; s <= 1; s++) {
			Block b = part(s, h, a);
			if(b != ModBlocks.struct_lithograph_core) count.merge(b, 1, Integer::sum);
		}
		java.util.List<ItemStack> list = new java.util.ArrayList<>();
		for(java.util.Map.Entry<Block, Integer> e : count.entrySet()) {
			for(int left = e.getValue(); left > 0; left -= 64) list.add(new ItemStack(e.getKey(), Math.min(64, left)));
		}
		return list.toArray(new ItemStack[0]);
	}

	public void assemble(World world, int x, int y, int z) {
		ForgeDirection dir = ForgeDirection.getOrientation(world.getBlockMetadata(x, y, z));
		if(dir.offsetX == 0 && dir.offsetZ == 0) return;
		ForgeDirection side = dir.getRotation(ForgeDirection.UP);
		for(int h = 0; h < 3; h++) for(int a = -HALF_LENGTH; a <= HALF_LENGTH; a++) for(int s = -1; s <= 1; s++) {
			int px = x + a * dir.offsetX + s * side.offsetX;
			int pz = z + a * dir.offsetZ + s * side.offsetZ;
			if(!world.blockExists(px, y + h, pz) || world.getBlock(px, y + h, pz) != part(s, h, a)) return;
			if((h != 0 || a != 0 || s != 0) && world.getBlockMetadata(px, y + h, pz) != 0) return;
		}
		// fillSpace takes the clicked position and the offset back to the core, rotatePorts() is shifted the same way
		int o = getOffset();
		if(world.setBlock(x, y, z, this, offset + dir.ordinal(), 3)) fillSpace(world, x + dir.offsetX * o, y, z + dir.offsetZ * o, dir, -o);
	}

	@Override public int quantityDropped(java.util.Random random) { return 0; }

	@Override
	public void onBlockHarvested(World world, int x, int y, int z, int meta, EntityPlayer player) {
		if(world.isRemote || player.capabilities.isCreativeMode || findCore(world, x, y, z) == null) return;
		dropBlockAsItem(world, x, y, z, new ItemStack(ModBlocks.struct_lithograph_core));
		for(ItemStack part : parts()) dropBlockAsItem(world, x, y, z, part);
	}

	private IIcon portIcon;
	@Override @SideOnly(Side.CLIENT)
	public void registerBlockIcons(IIconRegister reg) {
		super.registerBlockIcons(reg);
		portIcon = reg.registerIcon("hbm:cm_port_steel");
	}

	@Override @SideOnly(Side.CLIENT)
	public IIcon getIcon(int side, int meta) {
		return hasExtra(meta) && side >= 2 ? portIcon : blockIcon;
	}

	@Override public int getRenderType() { return 0; }
	@Override public boolean isOpaqueCube() { return true; }
	@Override public boolean renderAsNormalBlock() { return true; }

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		return this.standardOpenBehavior(world, x, y, z, player, 0);
	}

	@Override
	public int[][] getAllPorts(ForgeDirection dir) {
		return rotatePorts(new int[][] {
			{1, 0, -3, 5}, {1, 0, 0, 5}, {1, 0, 3, 5},
			{-1, 0, -3, 4}, {-1, 0, 0, 4}, {-1, 0, 3, 4}
		}, dir);
	}

	@Override
	protected void fillSpace(World world, int x, int y, int z, ForgeDirection dir, int o) {
		super.fillSpace(world, x, y, z, dir, o);
		for(int[] p : getAllPorts(dir)) makeExtra(world, x + p[0], y + p[1], z + p[2]);
	}

	/** The beam must run along the long axis, on the centre line, at the height of the middle block (one above the core). */
	@Override
	public TileEntity getReceiverTile(World world, int x, int y, int z, ForgeDirection beamDir) {
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return null;
		ForgeDirection facing = ForgeDirection.getOrientation(world.getBlockMetadata(pos[0], pos[1], pos[2]) - offset);
		if(beamDir != facing && beamDir != facing.getOpposite()) return null;
		if(y != pos[1] + 1 || x != pos[0] - beamDir.offsetX * HALF_LENGTH || z != pos[2] - beamDir.offsetZ * HALF_LENGTH) return null;
		if(facing.offsetX == 0 && x != pos[0]) return null;
		if(facing.offsetZ == 0 && z != pos[2]) return null;
		return world.getTileEntity(pos[0], pos[1], pos[2]);
	}

	@Override
	public void printHook(Pre event, World world, int x, int y, int z) {
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return;
		TileEntity te = world.getTileEntity(pos[0], pos[1], pos[2]);
		if(!(te instanceof TileEntityMachineLithograph)) return;
		List<String> text = ((TileEntityMachineLithograph) te).getLookInfo();
		ILookOverlay.printGeneric(event, I18nUtil.resolveKey(getUnlocalizedName() + ".name"), 0xffff00, 0x404000, text);
	}
}
