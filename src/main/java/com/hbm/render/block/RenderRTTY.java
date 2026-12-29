package com.hbm.render.block;

import com.hbm.blocks.network.RadioTorchBase;
import com.hbm.handler.ae2.AE2FacadeHelper;
import com.hbm.interfaces.NotableComments;
import com.hbm.main.ResourceManager;
import com.hbm.render.loader.HFRWavefrontObject;
import com.hbm.render.util.ObjUtil;
import com.hbm.tileentity.network.IRadioTorchFacadeHost;
import com.hbm.tileentity.network.RadioTorchFacadeStorage;
import com.hbm.tileentity.network.TileEntityRadioTorchBase;
import com.hbm.tileentity.network.TileEntityRadioTorchLogic;

import cpw.mods.fml.client.registry.ISimpleBlockRenderingHandler;
import net.minecraft.block.Block;
import net.minecraft.client.renderer.RenderBlocks;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.IIcon;
import net.minecraft.world.IBlockAccess;
import net.minecraftforge.common.util.ForgeDirection;

@NotableComments
public class RenderRTTY implements ISimpleBlockRenderingHandler {

	private static final float[] FACE_SHADE = new float[] { 0.5F, 1.0F, 0.8F, 0.8F, 0.6F, 0.6F };

	@Override
	public void renderInventoryBlock(Block block, int metadata, int modelId, RenderBlocks renderer) { }

	@Override
	public boolean renderWorldBlock(IBlockAccess world, int x, int y, int z, Block block, int modelId, RenderBlocks renderer) {

		int pass = RadioTorchBase.getCurrentRenderPass();
		boolean isBreaking = renderer.overrideBlockTexture != null;
		boolean rendered = false;

		Tessellator tessellator = Tessellator.instance;
		TileEntity tile = world.getTileEntity(x, y, z);

		if(pass == 0 || isBreaking) {
			renderTorch(world, x, y, z, block, tile, renderer, tessellator);
			rendered = true;
		}

		if(tile instanceof IRadioTorchFacadeHost) {
			RadioTorchFacadeStorage facades = ((IRadioTorchFacadeHost) tile).getFacades();
			if(facades.hasAnyFacade()) {
				if(renderFacades(world, x, y, z, block, facades, renderer, tessellator, pass, isBreaking)) {
					rendered = true;
				}
			}
		}

		return rendered;
	}

	private void renderTorch(IBlockAccess world, int x, int y, int z, Block block, TileEntity tile, RenderBlocks renderer, Tessellator tessellator) {
		int brightness = block.getMixedBrightnessForBlock(world, x, y, z);
		tessellator.setBrightness(brightness);
		tessellator.setColorOpaque_F(1, 1, 1);

		IIcon icon = renderer.overrideBlockTexture != null ? renderer.overrideBlockTexture : block.getIcon(0, 0);
		int meta = world.getBlockMetadata(x, y, z);

		if(renderer.overrideBlockTexture == null) {
			if(tile instanceof TileEntityRadioTorchBase) {
				TileEntityRadioTorchBase rtty = (TileEntityRadioTorchBase) tile;

				if(rtty.lastState > 0) {
					icon = block.getIcon(1, 0);
				}
			}
			//consequences of my actions
			if(tile instanceof TileEntityRadioTorchLogic) {
				TileEntityRadioTorchLogic rtty = (TileEntityRadioTorchLogic) tile;

				if(rtty.lastState > 0) {
					icon = block.getIcon(1, 0);
				}
			}
		}

		float flip = 0;
		float rotation = 0;

		if(meta == 0)
			flip = (float) Math.PI;

		if(meta == 2)
			rotation = 90F / 180F * (float) Math.PI;

		if(meta == 3)
			rotation = 270F / 180F * (float) Math.PI;

		if(meta == 4)
			rotation = 180F / 180F * (float) Math.PI;

		if(rotation != 0F || meta == 5)
			flip = (float) Math.PI * 0.5F;

		//using OBJ here because vanilla's block renderer is so broken it's not even funny anymore
		//mojang genuinely doesn't know how on earth UVs work
		tessellator.addTranslation(x + 0.5F, y + 0.5F, z + 0.5F);
		ObjUtil.renderWithIcon((HFRWavefrontObject) ResourceManager.rtty, icon, tessellator, rotation, flip, false);
		tessellator.addTranslation(-x - 0.5F, -y - 0.5F, -z - 0.5F);
	}

	private boolean renderFacades(IBlockAccess world, int x, int y, int z, Block block, RadioTorchFacadeStorage facades, RenderBlocks renderer, Tessellator tessellator, int pass, boolean isBreaking) {
		boolean rendered = false;
		boolean transparentMode = !isBreaking && AE2FacadeHelper.isTransparentFacadeMode();

		boolean prevRenderAllFaces = renderer.renderAllFaces;
		boolean prevFlip = renderer.flipTexture;
		boolean prevEnableAO = renderer.enableAO;
		int prevRotBottom = renderer.uvRotateBottom;
		int prevRotTop = renderer.uvRotateTop;
		int prevRotNorth = renderer.uvRotateNorth;
		int prevRotSouth = renderer.uvRotateSouth;
		int prevRotWest = renderer.uvRotateWest;
		int prevRotEast = renderer.uvRotateEast;

		try {
			renderer.renderAllFaces = false;
			renderer.flipTexture = false;
			renderer.uvRotateBottom = 0;
			renderer.uvRotateTop = 0;
			renderer.uvRotateNorth = 0;
			renderer.uvRotateSouth = 0;
			renderer.uvRotateWest = 0;
			renderer.uvRotateEast = 0;

			for(int side = 0; side < 6; side++) {
				if(!facades.hasFacade(side)) continue;

				Block facadeBlock = facades.getFacadeBlock(side);
				if(facadeBlock == null) continue;

				int facadeMeta = facades.getFacadeMeta(side);
				boolean renderInAlphaPass = transparentMode || facadeBlock.canRenderInPass(1);

				if(!isBreaking) {
					if(pass == 0 && renderInAlphaPass) {
						continue;
					} else if(pass == 1 && !renderInAlphaPass) {
						continue;
					}
				}

				AxisAlignedBB box = facades.getFacadeBox(side);
				if(box == null) continue;

				int color = isBreaking ? 0xFFFFFF : facades.getFacadeColor(side);
				boolean isTransparent = transparentMode || facades.isFacadeTransparent(side);

				if(transparentMode) {
					float r = ((color >> 16) & 255) / 255.0F;
					float g = ((color >> 8) & 255) / 255.0F;
					float b = (color & 255) / 255.0F;
					renderTranslucentPlate(world, x, y, z, block, facadeBlock, facadeMeta, side, facades, box, r, g, b, 0.3F, tessellator);
					rendered = true;
				} else {
					RadioTorchBase.FACADE_RENDER_STATE.set(new RadioTorchBase.FacadeRenderState(facadeBlock, facadeMeta, color, side, isTransparent, facades, isBreaking));
					renderer.setRenderBounds(box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
					renderer.renderStandardBlock(block, x, y, z);
					rendered = true;
				}
			}
		} finally {
			RadioTorchBase.FACADE_RENDER_STATE.remove();
			renderer.renderAllFaces = prevRenderAllFaces;
			renderer.flipTexture = prevFlip;
			renderer.enableAO = prevEnableAO;
			renderer.uvRotateBottom = prevRotBottom;
			renderer.uvRotateTop = prevRotTop;
			renderer.uvRotateNorth = prevRotNorth;
			renderer.uvRotateSouth = prevRotSouth;
			renderer.uvRotateWest = prevRotWest;
			renderer.uvRotateEast = prevRotEast;
			renderer.setRenderBounds(0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D);
			tessellator.setColorOpaque_F(1.0F, 1.0F, 1.0F);
		}

		return rendered;
	}

	/**
	 * Renders a translucent facade plate directly into the Tessellator for AE2's CableView transparent-facade mode.
	 */
	private void renderTranslucentPlate(IBlockAccess world, int x, int y, int z, Block torchBlock, Block facadeBlock, int facadeMeta, int facadeSide, RadioTorchFacadeStorage storage, AxisAlignedBB box, float r, float g, float b, float alpha, Tessellator tess) {
		double minX = box.minX, minY = box.minY, minZ = box.minZ;
		double maxX = box.maxX, maxY = box.maxY, maxZ = box.maxZ;
		double x0 = x + minX, y0 = y + minY, z0 = z + minZ;
		double x1 = x + maxX, y1 = y + maxY, z1 = z + maxZ;

		int brightness = torchBlock.getMixedBrightnessForBlock(world, x, y, z);

		for(int face = 0; face < 6; face++) {
			ForgeDirection dir = ForgeDirection.getOrientation(face);
			if(!RadioTorchBase.shouldFacadeSideBeRendered(world, x + dir.offsetX, y + dir.offsetY, z + dir.offsetZ, face, facadeSide, true, storage, false)) {
				continue;
			}

			IIcon icon = facadeBlock.getIcon(face, facadeMeta);
			if(icon == null) icon = torchBlock.getIcon(0, 0);
			if(icon == null) continue;

			float shade = FACE_SHADE[face];
			tess.setBrightness(brightness);
			tess.setColorRGBA_F(r * shade, g * shade, b * shade, alpha);

			double u0, u1, v0, v1;
			switch(face) {
				case 0: // DOWN
					u0 = icon.getInterpolatedU(minX * 16.0D);
					u1 = icon.getInterpolatedU(maxX * 16.0D);
					v0 = icon.getInterpolatedV(minZ * 16.0D);
					v1 = icon.getInterpolatedV(maxZ * 16.0D);
					tess.addVertexWithUV(x0, y0, z1, u0, v1);
					tess.addVertexWithUV(x0, y0, z0, u0, v0);
					tess.addVertexWithUV(x1, y0, z0, u1, v0);
					tess.addVertexWithUV(x1, y0, z1, u1, v1);
					break;
				case 1: // UP
					u0 = icon.getInterpolatedU(minX * 16.0D);
					u1 = icon.getInterpolatedU(maxX * 16.0D);
					v0 = icon.getInterpolatedV(minZ * 16.0D);
					v1 = icon.getInterpolatedV(maxZ * 16.0D);
					tess.addVertexWithUV(x1, y1, z1, u1, v1);
					tess.addVertexWithUV(x1, y1, z0, u1, v0);
					tess.addVertexWithUV(x0, y1, z0, u0, v0);
					tess.addVertexWithUV(x0, y1, z1, u0, v1);
					break;
				case 2: // NORTH
					u0 = icon.getInterpolatedU((1.0D - maxX) * 16.0D);
					u1 = icon.getInterpolatedU((1.0D - minX) * 16.0D);
					v0 = icon.getInterpolatedV((1.0D - maxY) * 16.0D);
					v1 = icon.getInterpolatedV((1.0D - minY) * 16.0D);
					tess.addVertexWithUV(x0, y1, z0, u1, v0);
					tess.addVertexWithUV(x1, y1, z0, u0, v0);
					tess.addVertexWithUV(x1, y0, z0, u0, v1);
					tess.addVertexWithUV(x0, y0, z0, u1, v1);
					break;
				case 3: // SOUTH
					u0 = icon.getInterpolatedU(minX * 16.0D);
					u1 = icon.getInterpolatedU(maxX * 16.0D);
					v0 = icon.getInterpolatedV((1.0D - maxY) * 16.0D);
					v1 = icon.getInterpolatedV((1.0D - minY) * 16.0D);
					tess.addVertexWithUV(x0, y1, z1, u0, v0);
					tess.addVertexWithUV(x0, y0, z1, u0, v1);
					tess.addVertexWithUV(x1, y0, z1, u1, v1);
					tess.addVertexWithUV(x1, y1, z1, u1, v0);
					break;
				case 4: // WEST
					u0 = icon.getInterpolatedU(minZ * 16.0D);
					u1 = icon.getInterpolatedU(maxZ * 16.0D);
					v0 = icon.getInterpolatedV((1.0D - maxY) * 16.0D);
					v1 = icon.getInterpolatedV((1.0D - minY) * 16.0D);
					tess.addVertexWithUV(x0, y1, z1, u1, v0);
					tess.addVertexWithUV(x0, y1, z0, u0, v0);
					tess.addVertexWithUV(x0, y0, z0, u0, v1);
					tess.addVertexWithUV(x0, y0, z1, u1, v1);
					break;
				case 5: // EAST
					u0 = icon.getInterpolatedU((1.0D - maxZ) * 16.0D);
					u1 = icon.getInterpolatedU((1.0D - minZ) * 16.0D);
					v0 = icon.getInterpolatedV((1.0D - maxY) * 16.0D);
					v1 = icon.getInterpolatedV((1.0D - minY) * 16.0D);
					tess.addVertexWithUV(x1, y0, z1, u0, v1);
					tess.addVertexWithUV(x1, y0, z0, u1, v1);
					tess.addVertexWithUV(x1, y1, z0, u1, v0);
					tess.addVertexWithUV(x1, y1, z1, u0, v0);
					break;
			}
		}
	}

	@Override
	public boolean shouldRender3DInInventory(int modelId) {
		return false;
	}

	@Override
	public int getRenderId() {
		return RadioTorchBase.renderID;
	}
}
