package com.hbm.render.entity.projectile;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.ModBlocks;
import com.hbm.entity.projectile.EntityRBMKShield;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.entity.Render;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.entity.Entity;
import net.minecraft.util.IIcon;
import net.minecraft.util.ResourceLocation;

public class RenderRBMKShield extends Render {

	@Override
	public void doRender(Entity entity, double x, double y, double z, float f0, float interp) {

		EntityRBMKShield shield = (EntityRBMKShield) entity;
		int[][] mask = shield.getMask();
		if(mask.length == 0) return;
		float axis = shield.getAxis();

		GL11.glPushMatrix();
		GL11.glTranslated(x, y + 0.5D, z);
		GL11.glRotatef(shield.lastTilt + (shield.tilt - shield.lastTilt) * interp, (float) Math.cos(axis), 0, (float) Math.sin(axis));
		GL11.glDisable(GL11.GL_CULL_FACE);
		bindTexture(TextureMap.locationBlocksTexture);

		Tessellator tess = Tessellator.instance;
		tess.startDrawingQuads();

		for(int i = 0; i < mask.length; i++) for(int k = 0; k < mask[i].length; k++) {
			if(mask[i][k] < 0) continue;
			IIcon icon = ModBlocks.rbmk_shield.getIcon(1, mask[i][k]);

			double x0 = i - mask.length / 2D, x1 = x0 + 1, z0 = k - mask[i].length / 2D, z1 = z0 + 1;
			quad(tess, icon, 0, 1, 0, x0, 0.5, z0, x0, 0.5, z1, x1, 0.5, z1, x1, 0.5, z0);
			quad(tess, icon, 0, -1, 0, x0, -0.5, z0, x1, -0.5, z0, x1, -0.5, z1, x0, -0.5, z1);
			if(!EntityRBMKShield.isInMask(mask, i - 1, k)) quad(tess, icon, -1, 0, 0, x0, -0.5, z0, x0, -0.5, z1, x0, 0.5, z1, x0, 0.5, z0);
			if(!EntityRBMKShield.isInMask(mask, i + 1, k)) quad(tess, icon, 1, 0, 0, x1, -0.5, z0, x1, 0.5, z0, x1, 0.5, z1, x1, -0.5, z1);
			if(!EntityRBMKShield.isInMask(mask, i, k - 1)) quad(tess, icon, 0, 0, -1, x0, -0.5, z0, x0, 0.5, z0, x1, 0.5, z0, x1, -0.5, z0);
			if(!EntityRBMKShield.isInMask(mask, i, k + 1)) quad(tess, icon, 0, 0, 1, x0, -0.5, z1, x1, -0.5, z1, x1, 0.5, z1, x0, 0.5, z1);
		}

		tess.draw();
		GL11.glEnable(GL11.GL_CULL_FACE);
		GL11.glPopMatrix();
	}

	private void quad(Tessellator tess, IIcon icon, float nX, float nY, float nZ, double... v) {
		tess.setNormal(nX, nY, nZ);
		tess.addVertexWithUV(v[0], v[1], v[2], icon.getMinU(), icon.getMinV());
		tess.addVertexWithUV(v[3], v[4], v[5], icon.getMinU(), icon.getMaxV());
		tess.addVertexWithUV(v[6], v[7], v[8], icon.getMaxU(), icon.getMaxV());
		tess.addVertexWithUV(v[9], v[10], v[11], icon.getMaxU(), icon.getMinV());
	}

	@Override
	protected ResourceLocation getEntityTexture(Entity entity) {
		return TextureMap.locationBlocksTexture;
	}
}
