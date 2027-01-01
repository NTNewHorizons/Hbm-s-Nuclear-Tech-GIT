package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.machine.rbmk.RBMKMiniPanelBase;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.main.ResourceManager;
import com.hbm.util.ColorUtil;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.MathHelper;

/** For control panels that combine the instruments of the simple RBMK panels. All positions are the center of the instrument, +z is to the left */
public abstract class RenderRBMKPanel extends TileEntitySpecialRenderer {

	protected static final int TEXT = 0x00ff00;
	protected static final int RED = 0xe02010;
	protected static final int YELLOW = 0xffd800;
	protected static final int GREEN = 0x20c010;

	protected abstract void renderPanel(TileEntity te, float interp);

	@Override
	public void renderTileEntityAt(TileEntity te, double x, double y, double z, float interp) {

		GL11.glPushMatrix();
		GL11.glTranslated(x + 0.5, y, z + 0.5);
		GL11.glEnable(GL11.GL_CULL_FACE);
		GL11.glEnable(GL11.GL_LIGHTING);

		switch(te.getBlockMetadata()) {
		case 2: GL11.glRotatef(90, 0F, 1F, 0F); break;
		case 4: GL11.glRotatef(180, 0F, 1F, 0F); break;
		case 3: GL11.glRotatef(270, 0F, 1F, 0F); break;
		case 5: GL11.glRotatef(0, 0F, 1F, 0F); break;
		}
		RBMKMiniPanelBase.applyTilt(te);

		GL11.glTranslated(0.25, 0, 0);
		this.renderPanel(te, interp);

		GL11.glColor3f(1F, 1F, 1F);
		GL11.glPopMatrix();
	}

	protected static boolean blink() {
		return System.currentTimeMillis() % 1000 < 500;
	}

	protected static double getShare(FluidTank tank) {
		return tank.getMaxFill() <= 0 ? 0D : MathHelper.clamp_double((double) tank.getFill() / tank.getMaxFill(), 0D, 1D);
	}

	protected static void color(int color, float mult) {
		GL11.glColor3f(ColorUtil.fr(color) * mult, ColorUtil.fg(color) * mult, ColorUtil.fb(color) * mult);
	}

	protected void label(String text, double y, double z, double width) {
		label(text, 0.01, y, z, width, 0.0125F, TEXT, true);
	}

	protected void label(String text, double x, double y, double z, double width, float scale, int color, boolean glow) {
		if(text == null || text.isEmpty()) return;
		FontRenderer font = Minecraft.getMinecraft().fontRenderer;
		int length = font.getStringWidth(text);
		float f3 = Math.min(scale, (float) width / Math.max(length, 1));

		GL11.glPushMatrix();
		GL11.glTranslated(x, y, z);
		GL11.glScalef(f3, -f3, f3);
		GL11.glNormal3f(0.0F, 0.0F, -1.0F);
		GL11.glRotatef(90, 0, 1, 0);
		if(glow) RenderArcFurnace.fullbright(true);
		font.drawString(text, -length / 2, -font.FONT_HEIGHT / 2, color);
		if(glow) RenderArcFurnace.fullbright(false);
		GL11.glPopMatrix();
	}

	protected void numitron(String value, double y, double z, double size) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, y, z);
		GL11.glScaled(1, size, size);
		GL11.glTranslated(0, -0.5625, 0);

		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_numitron_tex);
		ResourceManager.rbmk_numitron.renderAll();

		RenderArcFurnace.fullbright(true);
		GL11.glEnable(GL11.GL_LIGHTING);
		this.bindTexture(ResourceManager.rbmk_numitron_lights_tex);

		double w = 8D / 200D;
		double h = 13D / 200D;
		Tessellator tess = Tessellator.instance;
		tess.startDrawingQuads();
		tess.setNormal(0F, 1F, 0F);
		for(int i = 0; i < Math.min(value.length(), 7); i++) {
			int index = "0123456789kMGTPE  -.".indexOf(value.charAt(value.length() - 1 - i));
			if(index < 0 || value.charAt(value.length() - 1 - i) == ' ') continue;
			double zOffset = (3 - i) * 0.1D;
			double u = index % 10 * 0.1D;
			double v = index / 10 * 0.5D;
			tess.addVertexWithUV(0.03135, 0.5625 - h, w - zOffset, u, v + 0.5);
			tess.addVertexWithUV(0.03135, 0.5625 + h, w - zOffset, u, v);
			tess.addVertexWithUV(0.03135, 0.5625 + h, -w - zOffset, u + 0.1, v);
			tess.addVertexWithUV(0.03135, 0.5625 - h, -w - zOffset, u + 0.1, v + 0.5);
		}
		tess.draw();
		RenderArcFurnace.fullbright(false);
		GL11.glPopMatrix();
	}

	/** At a value of 1 the needle is at the beginning of the red zone */
	protected void gauge(double value, double y, double z) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, y - 0.5625, z);

		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_gauge_tex);
		ResourceManager.rbmk_gauge.renderPart("Gauge");

		color(0x800000, 1F);
		GL11.glTranslated(0, 0.4375, -0.125);
		GL11.glRotated(MathHelper.clamp_double(value * 50D, 0D, 80D) - 85D, -1, 0, 0);
		GL11.glTranslated(0, -0.4375, 0.125);
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		RenderArcFurnace.fullbright(true);
		GL11.glEnable(GL11.GL_LIGHTING);
		ResourceManager.rbmk_gauge.renderPart("Needle");
		RenderArcFurnace.fullbright(false);
		GL11.glEnable(GL11.GL_TEXTURE_2D);
		GL11.glPopMatrix();
	}

	protected void socket(double y, double z) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, y - 0.5625, z);
		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_keypad_tex);
		ResourceManager.rbmk_button.renderPart("Socket");
		GL11.glPopMatrix();
	}

	/** Small version of the buttons, used as a status light */
	protected void lamp(int color, boolean lit, double y, double z, double size) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, y, z);
		GL11.glScaled(0.5, size, size);
		GL11.glTranslated(0, -0.5625, 0);
		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_keypad_tex);
		ResourceManager.rbmk_button.renderPart("Socket");
		color(color, lit ? 1F : 0.3F);
		if(lit) RenderArcFurnace.fullbright(true);
		ResourceManager.rbmk_button.renderPart("Button");
		if(lit) RenderArcFurnace.fullbright(false);
		GL11.glPopMatrix();
	}

	protected void indicator(int color, boolean lit, String[] lines, double y, double z) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, y - 0.5, z);
		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_indicator_tex);
		ResourceManager.rbmk_indicator.renderPart("Base");
		color(color, lit ? 1F : 0.5F);
		if(lit) RenderArcFurnace.fullbright(true);
		ResourceManager.rbmk_indicator.renderPart("Light");
		if(lit) RenderArcFurnace.fullbright(false);
		// all lines in the same size
		int length = 1;
		for(String line : lines) length = Math.max(length, Minecraft.getMinecraft().fontRenderer.getStringWidth(line));
		float scale = Math.min(0.009F, 0.35F / length);
		for(int i = 0; i < lines.length; i++) label(lines[i], 0.0725, 0.5 + ((lines.length - 1) * 0.5 - i) * scale * 9.5, 0, 0.36, scale, 0x000000, false);
		GL11.glPopMatrix();
	}

	/** Part of a texture that faces the viewer, left and top are relative to the lower left corner of the panel */
	protected static void quad(Tessellator tess, double x, double left, double top, double width, double height, double u0, double v0, double u1, double v1) {
		double z = 0.5 - left;
		tess.addVertexWithUV(x, top - height, z, u0, v1);
		tess.addVertexWithUV(x, top - height, z - width, u1, v1);
		tess.addVertexWithUV(x, top, z - width, u1, v0);
		tess.addVertexWithUV(x, top, z, u0, v0);
	}
}
