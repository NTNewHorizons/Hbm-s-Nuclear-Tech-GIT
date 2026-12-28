package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.machine.MachineLithograph;
import com.hbm.config.ElectronicsConfig;
import com.hbm.render.util.SmallBlockPronter;

import net.minecraft.block.Block;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraftforge.common.util.ForgeDirection;

public class RenderLithographMultiblock extends TileEntitySpecialRenderer {

	@Override
	public void renderTileEntityAt(TileEntity te, double x, double y, double z, float interp) {
		ForgeDirection dir = ForgeDirection.getOrientation(te.getBlockMetadata());
		if(!ElectronicsConfig.photolithography || dir.offsetX == 0 && dir.offsetZ == 0) return;
		ForgeDirection side = dir.getRotation(ForgeDirection.UP);

		GL11.glPushMatrix();
		GL11.glTranslated(x, y, z);
		bindTexture(TextureMap.locationBlocksTexture);
		SmallBlockPronter.startDrawing();

		for(int h = 0; h < MachineLithograph.HEIGHT; h++) for(int a = -MachineLithograph.HALF_LENGTH; a <= MachineLithograph.HALF_LENGTH; a++) for(int s = -1; s <= 1; s++) {
			Block part = MachineLithograph.part(s, h, a);
			int meta = MachineLithograph.partMeta(s, h, a);
			int dx = a * dir.offsetX + s * side.offsetX;
			int dz = a * dir.offsetZ + s * side.offsetZ;
			if(te.getWorldObj().getBlock(te.xCoord + dx, te.yCoord + h, te.zCoord + dz) != part || te.getWorldObj().getBlockMetadata(te.xCoord + dx, te.yCoord + h, te.zCoord + dz) != meta) SmallBlockPronter.drawSmolBlockAt(part, meta, dx, h, dz);
		}

		SmallBlockPronter.draw();
		GL11.glPopMatrix();
	}
}
