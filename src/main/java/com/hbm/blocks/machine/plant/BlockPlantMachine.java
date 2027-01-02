package com.hbm.blocks.machine.plant;

import java.util.ArrayList;
import java.util.List;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ILookOverlay;
import com.hbm.blocks.ITooltipProvider;
import com.hbm.lib.RefStrings;
import com.hbm.tileentity.TilePort.PortDef;
import com.hbm.tileentity.machine.plant.IPlantMachine;
import com.hbm.tileentity.machine.plant.IPlantMachine.PlantPort;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.block.IToolable;
import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.texture.IIconRegister;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraftforge.client.event.RenderGameOverlayEvent.Pre;
import net.minecraftforge.common.util.ForgeDirection;

/** Power plant multiblocks without a model, drawn as plain steel boxes with tinted port blocks */
public abstract class BlockPlantMachine extends BlockDummyable implements ILookOverlay, ITooltipProvider, IToolable {

	@SideOnly(Side.CLIENT) protected IIcon iconPort;

	public BlockPlantMachine(Material mat) {
		super(mat);
	}

	/** Port blocks relative to the core: left/right, up, back/front, face (ForgeDirection, unrotated), PlantPort ordinal */
	protected abstract int[][] getPortLayout();

	@Override public int getRenderType() { return 0; }
	@Override public boolean isOpaqueCube() { return true; }
	@Override public boolean renderAsNormalBlock() { return true; }

	@Override
	public int[][] getAllPorts(ForgeDirection dir) {
		return rotatePorts(getPortLayout(), dir);
	}

	// rotatePorts results are offset for the placement code, this undoes that
	private int[][] getCorePorts(ForgeDirection dir) {
		int[][] ports = getAllPorts(dir);
		for(int[] port : ports) {
			port[0] += dir.offsetX * getOffset();
			port[2] += dir.offsetZ * getOffset();
		}
		return ports;
	}

	@Override
	public void fillSpace(World world, int x, int y, int z, ForgeDirection dir, int o) {
		super.fillSpace(world, x, y, z, dir, o);
		for(int[] port : getAllPorts(dir)) this.makeExtra(world, x + port[0], y + port[1], z + port[2]);
	}

	/** All ports of one kind for the core at the given position, or an empty array */
	public PortDef[] getPortDefs(TileEntity core, PlantPort kind) {
		int[][] layout = getPortLayout();
		int[][] ports = getCorePorts(ForgeDirection.getOrientation(core.getBlockMetadata() - offset));
		List<PortDef> defs = new ArrayList<>();
		for(int i = 0; i < ports.length; i++) {
			if(layout[i][4] != kind.ordinal()) continue;
			defs.add(PortDef.make(core.xCoord + ports[i][0], core.yCoord + ports[i][1], core.zCoord + ports[i][2], ForgeDirection.getOrientation(ports[i][3])));
		}
		return defs.toArray(new PortDef[0]);
	}

	// findCore uses a shared list, which is not safe to use from chunk rendering threads
	private int[] traceCore(IBlockAccess world, int x, int y, int z) {
		for(int i = 0; i < 32; i++) {
			if(world.getBlock(x, y, z) != this) return null;
			int meta = world.getBlockMetadata(x, y, z);
			if(meta >= 12) return new int[] {x, y, z, meta};
			ForgeDirection dir = ForgeDirection.getOrientation(meta >= extra ? meta - extra : meta).getOpposite();
			x += dir.offsetX;
			y += dir.offsetY;
			z += dir.offsetZ;
		}
		return null;
	}

	public PlantPort getPortAt(IBlockAccess world, int x, int y, int z) {
		if(!hasExtra(world.getBlockMetadata(x, y, z))) return null;
		int[] core = traceCore(world, x, y, z);
		if(core == null) return null;
		int[][] layout = getPortLayout();
		int[][] ports = getCorePorts(ForgeDirection.getOrientation(core[3] - offset));
		for(int i = 0; i < ports.length; i++) {
			if(core[0] + ports[i][0] == x && core[1] + ports[i][1] == y && core[2] + ports[i][2] == z) return PlantPort.values()[layout[i][4]];
		}
		return null;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void registerBlockIcons(IIconRegister reg) {
		super.registerBlockIcons(reg);
		this.iconPort = reg.registerIcon(RefStrings.MODID + ":cm_port_steel");
	}

	@Override
	@SideOnly(Side.CLIENT)
	public IIcon getIcon(int side, int meta) {
		return hasExtra(meta) ? this.iconPort : this.blockIcon;
	}

	@Override
	@SideOnly(Side.CLIENT)
	public int colorMultiplier(IBlockAccess world, int x, int y, int z) {
		PlantPort port = getPortAt(world, x, y, z);
		return port != null ? port.color : 0xFFFFFF;
	}

	@Override
	public boolean onScrew(World world, EntityPlayer player, int x, int y, int z, int side, float fX, float fY, float fZ, ToolType tool) {
		if(tool != ToolType.SCREWDRIVER) return false;
		if(world.isRemote) return true;
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return false;
		TileEntity te = world.getTileEntity(pos[0], pos[1], pos[2]);
		return te instanceof IPlantMachine && ((IPlantMachine) te).onScrewdriver(player);
	}

	@Override
	@SideOnly(Side.CLIENT)
	public void printHook(Pre event, World world, int x, int y, int z) {
		int[] pos = this.findCore(world, x, y, z);
		if(pos == null) return;
		TileEntity te = world.getTileEntity(pos[0], pos[1], pos[2]);
		if(!(te instanceof IPlantMachine)) return;

		PlantPort port = getPortAt(world, x, y, z);
		List<String> text = new ArrayList<>();
		if(port != null) text.add("&[" + port.color + "&]" + I18nUtil.resolveKey("plant.port." + port.name().toLowerCase(java.util.Locale.US)));
		((IPlantMachine) te).addOverlay(text, port);
		ILookOverlay.printGeneric(event, I18nUtil.resolveKey(getUnlocalizedName() + ".name"), 0xffff00, 0x404000, text);
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		this.addStandardInfo(stack, player, list, ext);
	}
}
