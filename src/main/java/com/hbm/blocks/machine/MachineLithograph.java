package com.hbm.blocks.machine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import com.hbm.blocks.ModBlocks;
import com.hbm.tileentity.machine.TileEntityLithographStruct;
import net.minecraft.block.Block;
import net.minecraft.item.ItemStack;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.BlockEnums.EnumCMCircuit;
import com.hbm.blocks.BlockEnums.EnumCMEngines;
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
 * Photolithography machine: a box 3 wide, 4 tall and 11 long. The FEL beam enters only the front end (the end facing
 * the player who placed it), through the middle column one block above the ground, the same height the FEL fires at.
 * Three ports on each long side, one block above the ground: two near the front end, one near the back end.
 */
public class MachineLithograph extends BlockDummyable implements IFELReceiverBlock, ILookOverlay {

	public static final int HALF_LENGTH = 5;
	public static final int HEIGHT = 4;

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

	@Override public int[] getDimensions() { return new int[] {HEIGHT - 1, 0, HALF_LENGTH, HALF_LENGTH, 1, 1}; }
	@Override public int getOffset() { return placeOffset; }
	@Override protected boolean isCorePreview() { return placeOffset == 0; }

	public static class Core extends BlockICFStruct {
		public Core() { super(Material.iron); }
		@Override public TileEntity createNewTileEntity(World world, int meta) { return new TileEntityLithographStruct(); }
	}

	// One layout for the server check, the construction hologram and NEI. A string per height, front end (where the beam enters) first.
	private static final String[] LAYOUT_CENTER = {
		"CCCCCXCCCCC",
		"GQQBVDEEDKK",
		"DBBDVBQDDKK",
		"CHSSSSSSSHC"
	};
	private static final String[] LAYOUT_SIDES = {
		"CSSSSSSSSSC",
		"DPPTTGGGGPC",
		"CGGVVGGGGSC",
		"CDDDDDDDDDC"
	};

	private static char symbol(int side, int height, int along) {
		return (side == 0 ? LAYOUT_CENTER : LAYOUT_SIDES)[height].charAt(HALF_LENGTH - along);
	}

	public static Block part(int side, int height, int along) {
		switch(symbol(side, height, along)) {
		case 'X': return ModBlocks.struct_lithograph_core;
		case 'C': return ModBlocks.cm_block;
		case 'S': return ModBlocks.cm_sheet;
		case 'P': return ModBlocks.cm_port;
		case 'V': return ModBlocks.cm_tank;
		case 'E': return ModBlocks.cm_engine;
		case 'K': return ModBlocks.cm_circuit;
		case 'H': return ModBlocks.cm_heat;
		case 'T': return ModBlocks.machine_transformer;
		case 'G': return ModBlocks.glass_polarized;
		case 'Q': return ModBlocks.glass_quartz;
		case 'B': return ModBlocks.deco_beryllium;
		default: return ModBlocks.deco_steel;
		}
	}

	public static int partMeta(int side, int height, int along) {
		switch(symbol(side, height, along)) {
		case 'E': return EnumCMEngines.DESH.ordinal();
		case 'K': return EnumCMCircuit.RED_COPPER.ordinal();
		default: return 0;
		}
	}

	/** Building materials (without the core), counted from the layout so they always match it */
	public static ItemStack[] parts() {
		Map<Block, ItemStack> count = new LinkedHashMap<>();
		for(int h = 0; h < HEIGHT; h++) for(int a = -HALF_LENGTH; a <= HALF_LENGTH; a++) for(int s = -1; s <= 1; s++) {
			Block b = part(s, h, a);
			if(b == ModBlocks.struct_lithograph_core) continue;
			ItemStack stack = count.get(b);
			if(stack == null) count.put(b, new ItemStack(b, 1, partMeta(s, h, a)));
			else stack.stackSize++;
		}
		List<ItemStack> list = new ArrayList<>();
		for(ItemStack stack : count.values()) {
			while(stack.stackSize > 64) list.add(stack.splitStack(64));
			list.add(stack);
		}
		return list.toArray(new ItemStack[0]);
	}

	public void assemble(World world, int x, int y, int z) {
		ForgeDirection dir = ForgeDirection.getOrientation(world.getBlockMetadata(x, y, z));
		if(dir.offsetX == 0 && dir.offsetZ == 0) return;
		ForgeDirection side = dir.getRotation(ForgeDirection.UP);
		for(int h = 0; h < HEIGHT; h++) for(int a = -HALF_LENGTH; a <= HALF_LENGTH; a++) for(int s = -1; s <= 1; s++) {
			int px = x + a * dir.offsetX + s * side.offsetX;
			int pz = z + a * dir.offsetZ + s * side.offsetZ;
			if(!world.blockExists(px, y + h, pz) || world.getBlock(px, y + h, pz) != part(s, h, a)) return;
			if((h != 0 || a != 0 || s != 0) && world.getBlockMetadata(px, y + h, pz) != partMeta(s, h, a)) return;
		}
		// fillSpace takes the clicked position and the offset back to the core, rotatePorts() is shifted the same way
		int o = getOffset();
		if(world.setBlock(x, y, z, this, offset + dir.ordinal(), 3)) fillSpace(world, x + dir.offsetX * o, y, z + dir.offsetZ * o, dir, -o);
	}

	/** The core and all building materials, whatever breaks it. Once the core is gone the other blocks drop nothing. */
	@Override
	public ArrayList<ItemStack> getDrops(World world, int x, int y, int z, int meta, int fortune) {
		ArrayList<ItemStack> list = new ArrayList<>();
		if(findCore(world, x, y, z) == null) return list;
		list.add(new ItemStack(ModBlocks.struct_lithograph_core));
		Collections.addAll(list, parts());
		return list;
	}

	/** Explosions always drop all of it, the chance would be rolled for every stack on its own */
	@Override
	public void dropBlockAsItemWithChance(World world, int x, int y, int z, int meta, float chance, int fortune) {
		super.dropBlockAsItemWithChance(world, x, y, z, meta, 1F, fortune);
	}

	@Override
	public boolean onBlockActivated(World world, int x, int y, int z, EntityPlayer player, int side, float hitX, float hitY, float hitZ) {
		return this.standardOpenBehavior(world, x, y, z, player, 0);
	}

	@Override
	public int[][] getAllPorts(ForgeDirection dir) {
		return rotatePorts(new int[][] {
			{1, 1, -4, 5}, {1, 1, 3, 5}, {1, 1, 4, 5},
			{-1, 1, -4, 4}, {-1, 1, 3, 4}, {-1, 1, 4, 4}
		}, dir);
	}

	@Override
	protected void fillSpace(World world, int x, int y, int z, ForgeDirection dir, int o) {
		super.fillSpace(world, x, y, z, dir, o);
		for(int[] p : getAllPorts(dir)) makeExtra(world, x + p[0], y + p[1], z + p[2]);
	}

	/** The beam must enter the front end face (the model has its window only there), on the centre line, one block above the core. */
	@Override
	public TileEntity getReceiverTile(World world, int x, int y, int z, ForgeDirection beamDir) {
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return null;
		ForgeDirection facing = ForgeDirection.getOrientation(world.getBlockMetadata(pos[0], pos[1], pos[2]) - offset);
		if(beamDir != facing.getOpposite()) return null;
		if(y != pos[1] + 1 || x != pos[0] - beamDir.offsetX * HALF_LENGTH || z != pos[2] - beamDir.offsetZ * HALF_LENGTH) return null;
		return world.getTileEntity(pos[0], pos[1], pos[2]);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void printHook(Pre event, World world, int x, int y, int z) {
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return;
		TileEntity te = world.getTileEntity(pos[0], pos[1], pos[2]);
		if(!(te instanceof TileEntityMachineLithograph)) return;
		List<String> text = ((TileEntityMachineLithograph) te).getLookInfo();
		ILookOverlay.printGeneric(event, I18nUtil.resolveKey(getUnlocalizedName() + ".name"), 0xffff00, 0x404000, text);
	}
}
