package com.hbm.blocks.machine.rbmk;

import com.hbm.util.i18n.I18nUtil;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;
import api.hbm.block.IToolable;
import com.hbm.inventory.gui.GUIPanelTilt;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKPanelBase;
import net.minecraft.client.Minecraft;
import net.minecraft.util.IIcon;
import net.minecraft.util.Vec3;
import net.minecraftforge.common.util.ForgeDirection;
import java.util.List;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.ITooltipProvider;
import com.hbm.lib.Library;
import com.hbm.render.block.ISBRHUniversal;
import com.hbm.render.util.RenderBlocksNT;

import cpw.mods.fml.relauncher.Side;
import cpw.mods.fml.relauncher.SideOnly;
import net.minecraft.block.Block;
import net.minecraft.block.BlockContainer;
import net.minecraft.block.material.Material;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.entity.EntityLivingBase;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.MathHelper;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;

public class RBMKMiniPanelBase extends BlockContainer implements ISBRHUniversal, ITooltipProvider, IToolable {

	public RBMKMiniPanelBase() {
		super(Material.iron);
		this.setHardness(3F);
		this.setResistance(30F);
	}

	@Override
	public TileEntity createNewTileEntity(World world, int meta) {
		return new TileEntityRBMKPanelBase();
	}

	@Override public int getRenderType() { return renderID; }
	@Override public boolean isOpaqueCube() { return false; }
	@Override public boolean renderAsNormalBlock() { return false; }
	
	@Override
	@SideOnly(Side.CLIENT)
	public boolean shouldSideBeRendered(IBlockAccess world, int x, int y, int z, int side) {
		return true;
	}

	/// TILT ///

	public static int getTilt(IBlockAccess world, int x, int y, int z) {
		TileEntity tile = world.getTileEntity(x, y, z);
		return tile instanceof TileEntityRBMKPanelBase ? ((TileEntityRBMKPanelBase) tile).getTilt() : 0;
	}

	/** Lower edge of the front side seen from the side, {depth, height}. Depth is relative to the center, positive is towards the viewer */
	private static double[] getLowerEdge(int tilt) {
		double rad = Math.toRadians(Math.abs(tilt));
		double sin = Math.sin(rad), cos = Math.cos(rad);
		return tilt >= 0 ? new double[] {0.25 + sin * 0.25, (1 - cos) * 0.75} : new double[] {0.25 - sin * 0.75, (1 - cos) * 0.25};
	}

	private static double[] getUpperEdge(int tilt) {
		double rad = Math.toRadians(tilt);
		double[] lower = getLowerEdge(tilt);
		return new double[] {lower[0] - Math.sin(rad), lower[1] + Math.cos(rad)};
	}

	/** For TESRs that are already rotated to face the viewer, moves everything that is made for an upright panel onto the tilted one */
	@SideOnly(Side.CLIENT)
	public static void applyTilt(TileEntity te) {
		int tilt = te instanceof TileEntityRBMKPanelBase ? ((TileEntityRBMKPanelBase) te).getTilt() : 0;
		if(tilt == 0) return;
		double[] lower = getLowerEdge(tilt);
		GL11.glTranslated(lower[0], lower[1], 0);
		GL11.glRotatef(tilt, 0F, 0F, 1F);
		GL11.glTranslated(-0.25, 0, 0);
	}

	private static int getAngle(int meta) {
		return meta == 2 ? 90 : meta == 4 ? 180 : meta == 3 ? 270 : 0;
	}

	/** Where on the front side the player is pointing at, from the top left {0, 0} to the bottom right {1, 1}, or null */
	public static double[] getPanelHit(World world, int x, int y, int z, EntityPlayer player, float hitX, float hitY, float hitZ) {
		double angle = Math.toRadians(getAngle(world.getBlockMetadata(x, y, z)));
		double sin = Math.sin(angle), cos = Math.cos(angle);
		Vec3 look = player.getLookVec();

		// same space as the TESRs, x is the depth and -z goes to the right
		double pX = (hitX - 0.5) * cos - (hitZ - 0.5) * sin, pZ = (hitX - 0.5) * sin + (hitZ - 0.5) * cos;
		double dX = look.xCoord * cos - look.zCoord * sin, dZ = look.xCoord * sin + look.zCoord * cos;

		int tilt = getTilt(world, x, y, z);
		double rad = Math.toRadians(tilt);
		double nX = Math.cos(rad), nY = Math.sin(rad);
		double[] lower = getLowerEdge(tilt);

		double facing = dX * nX + look.yCoord * nY;
		if(facing > -0.001) return null;
		double dist = ((lower[0] - pX) * nX + (lower[1] - hitY) * nY) / facing;
		if(dist < -0.05) return null;

		double qX = pX + dX * dist - lower[0], qY = hitY + look.yCoord * dist - lower[1], qZ = pZ + dZ * dist;
		double right = 0.5 - qZ;
		double down = 1 - (qY * nX - qX * nY);
		return right >= 0 && right <= 1 && down >= 0 && down <= 1 ? new double[] {right, down} : null;
	}

	@Override
	public boolean onScrew(World world, EntityPlayer player, int x, int y, int z, int side, float fX, float fY, float fZ, ToolType tool) {
		if(tool != ToolType.HAND_DRILL) return false;
		if(world.isRemote) this.openTiltGUI(world, x, y, z);
		return true;
	}

	@SideOnly(Side.CLIENT)
	private void openTiltGUI(World world, int x, int y, int z) {
		TileEntity tile = world.getTileEntity(x, y, z);
		if(tile instanceof TileEntityRBMKPanelBase) Minecraft.getMinecraft().displayGuiScreen(new GUIPanelTilt((TileEntityRBMKPanelBase) tile));
	}

	/// TILT END ///

	@Override
	public void setBlockBoundsBasedOnState(IBlockAccess world, int x, int y, int z) {

		int meta = world.getBlockMetadata(x, y, z);
		int tilt = getTilt(world, x, y, z);
		double[] lower = getLowerEdge(tilt), upper = getUpperEdge(tilt);
		float depth = (float) (Math.max(lower[0], upper[0]) + 0.5);
		float minY = tilt < 0 ? (float) lower[1] : 0F;
		float maxY = tilt > 0 ? (float) upper[1] : 1F;
		setBlockBounds(0, minY, 0, 1, maxY, 1);
		
		if(meta == Library.POS_X.ordinal()) setBlockBounds(0, minY, 0, depth, maxY, 1);
		if(meta == Library.POS_Z.ordinal()) setBlockBounds(0, minY, 0, 1, maxY, depth);
		if(meta == Library.NEG_X.ordinal()) setBlockBounds(1 - depth, minY, 0, 1, maxY, 1);
		if(meta == Library.NEG_Z.ordinal()) setBlockBounds(0, minY, 1 - depth, 1, maxY, 1);
	}

	@Override
	public AxisAlignedBB getCollisionBoundingBoxFromPool(World world, int x, int y, int z) {
		this.setBlockBoundsBasedOnState(world, x, y, z);
		return AxisAlignedBB.getBoundingBox(x + this.minX, y + this.minY, z + this.minZ, x + this.maxX, y + this.maxY, z + this.maxZ);
	}

	@Override
	public void onBlockPlacedBy(World world, int x, int y, int z, EntityLivingBase player, ItemStack itemStack) {
		int i = MathHelper.floor_double(player.rotationYaw * 4.0F / 360.0F + 0.5D) & 3;
		if(i == 0) world.setBlockMetadataWithNotify(x, y, z, 2, 2);
		if(i == 1) world.setBlockMetadataWithNotify(x, y, z, 5, 2);
		if(i == 2) world.setBlockMetadataWithNotify(x, y, z, 3, 2);
		if(i == 3) world.setBlockMetadataWithNotify(x, y, z, 4, 2);

		// panels next to each other usually belong to the same desk
		TileEntity tile = world.getTileEntity(x, y, z);
		if(world.isRemote || !(tile instanceof TileEntityRBMKPanelBase)) return;
		ForgeDirection side = ForgeDirection.getOrientation(world.getBlockMetadata(x, y, z)).getRotation(ForgeDirection.UP);
		for(ForgeDirection dir : new ForgeDirection[] {side, side.getOpposite()}) {
			TileEntity neighbor = world.getTileEntity(x + dir.offsetX, y, z + dir.offsetZ);
			if(neighbor instanceof TileEntityRBMKPanelBase && neighbor.getBlockMetadata() == world.getBlockMetadata(x, y, z)) {
				((TileEntityRBMKPanelBase) tile).setTilt(((TileEntityRBMKPanelBase) neighbor).getTilt());
				return;
			}
		}
	}

	@Override
	public void renderInventoryBlock(Block block, int meta, int modelId, Object renderBlocks) {

		GL11.glPushMatrix();
		RenderBlocks renderer = (RenderBlocks) renderBlocks;
		GL11.glRotatef(90.0F, 0.0F, 1.0F, 0.0F);
		GL11.glTranslatef(-0.5F, -0.5F, -0.5F);

		renderer.setRenderBounds(0.25D, 0D, 0D, 1D, 1D, 1D);
		RenderBlocksNT.renderStandardInventoryBlock(block, meta, renderer);
		GL11.glPopMatrix();
	}

	@Override
	public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int modelId, Object renderBlocks) {
		RenderBlocksNT renderer = RenderBlocksNT.INSTANCE.setWorld(world);
		
		Tessellator tessellator = Tessellator.instance;
		tessellator.setBrightness(block.getMixedBrightnessForBlock(world, x, y, z));
		tessellator.setColorOpaque_F(1, 1, 1);
		
		int meta = world.getBlockMetadata(x, y, z);
		int tilt = getTilt(world, x, y, z);
		if(tilt != 0) {
			renderTilted(tessellator, block.getIcon(0, meta), x, y, z, meta, tilt);
			return true;
		}
		
		renderer.setRenderBounds(meta == 4 ? 0.25D : 0D, 0D, meta == 2 ? 0.25D : 0D, meta == 5 ? 0.75D : 1D, 1D, meta == 3 ? 0.75D : 1D);
		renderer.renderStandardBlock(block, x, y, z);
		
		return true;
	}

	@SideOnly(Side.CLIENT)
	private static void renderTilted(Tessellator tess, IIcon icon, int x, int y, int z, int meta, int tilt) {
		double[] lower = getLowerEdge(tilt), upper = getUpperEdge(tilt);
		// outline of the panel seen from the side
		double[][] outline = tilt > 0 ?
				new double[][] { {-0.5, 0}, {lower[0], 0}, lower, upper, {-0.5, upper[1]} } :
				new double[][] { {-0.5, 1}, {upper[0], 1}, upper, lower, {-0.5, lower[1]} };

		double angle = Math.toRadians(getAngle(meta));
		double sin = Math.sin(angle), cos = Math.cos(angle);

		for(int i = 0; i < outline.length; i++) {
			double[] a = outline[i], b = outline[(i + 1) % outline.length];
			double length = Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]));
			if(length < 0.001) continue;

			double normalY = (a[0] - b[0]) / length * (tilt > 0 ? 1 : -1);
			float shade = (float) (normalY > 0 ? 0.7 + normalY * 0.3 : 0.7 + normalY * 0.2);
			tess.setColorOpaque_F(shade, shade, shade);
			double v = Math.min(length, 1) * 16;
			quad(tess, icon, x, y, z, sin, cos, new double[][] { {a[0], a[1], 0.5, 0, v}, {a[0], a[1], -0.5, 16, v}, {b[0], b[1], -0.5, 16, 0}, {b[0], b[1], 0.5, 0, 0} });
		}

		tess.setColorOpaque_F(0.6F, 0.6F, 0.6F);
		for(double side = -0.5; side <= 0.5; side++) {
			for(int[] corners : new int[][] { {0, 1, 2, 3}, {0, 3, 4, 4} }) {
				double[][] points = new double[4][];
				for(int i = 0; i < 4; i++) {
					double[] p = outline[corners[i]];
					points[i] = new double[] {p[0], p[1], side, (p[0] + 0.5) * 16, (1 - p[1]) * 16};
				}
				quad(tess, icon, x, y, z, sin, cos, points);
			}
		}
	}

	// both sides are drawn so that the order of the points doesn't matter
	@SideOnly(Side.CLIENT)
	private static void quad(Tessellator tess, IIcon icon, int x, int y, int z, double sin, double cos, double[][] points) {
		for(int i = 0; i < 8; i++) {
			double[] p = points[i < 4 ? i : 7 - i];
			tess.addVertexWithUV(x + 0.5 + p[0] * cos + p[2] * sin, y + p[1], z + 0.5 - p[0] * sin + p[2] * cos, icon.getInterpolatedU(p[3]), icon.getInterpolatedV(p[4]));
		}
	}

	@Override
	public void addInformation(ItemStack stack, EntityPlayer player, List list, boolean ext) {
		this.addStandardInfo(stack, player, list, ext);
		if(Keyboard.isKeyDown(Keyboard.KEY_LSHIFT)) list.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("desc.panelTilt"));
	}
}
