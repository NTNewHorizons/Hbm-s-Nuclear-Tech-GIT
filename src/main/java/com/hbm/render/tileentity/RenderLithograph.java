package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.blocks.BlockDummyable;
import com.hbm.blocks.ModBlocks;
import com.hbm.items.machine.ItemFELCrystal.EnumWavelengths;
import com.hbm.main.ResourceManager;
import com.hbm.render.item.ItemRenderBase;
import com.hbm.tileentity.machine.TileEntityMachineLithograph;

import net.minecraft.client.renderer.OpenGlHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.tileentity.TileEntitySpecialRenderer;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.Vec3;
import net.minecraftforge.client.IItemRenderer;

public class RenderLithograph extends TileEntitySpecialRenderer implements IItemRendererProvider {

	// aperture, mirrors and endpoint as (Y, Z), X is always 0
	private static final double[][] BEAM_PATH = {
			{1.5, 5.5},
			{1.5, 4.625},
			{2.75, 4.625},
			{2.25, 4},
			{2.8125, 3.375},
			{2.1875, 2.75},
			{2.1875, 2.0625}
	};
	// from the projection optics down to the wafer
	private static final double[][] WAFER_BEAM = {
			{1.9375, -1.25},
			{1.65625, -1.25}
	};

	@Override
	public void renderTileEntityAt(TileEntity tileEntity, double x, double y, double z, float interp) {
		TileEntityMachineLithograph machine = (TileEntityMachineLithograph) tileEntity;
		GL11.glPushMatrix();
		GL11.glTranslated(x + 0.5D, y, z + 0.5D);

		// The aperture is on +Z, 5.5 blocks from the centre of the core.
		switch(machine.getBlockMetadata() - BlockDummyable.offset) {
		case 2: GL11.glRotatef(180, 0, 1, 0); break;
		case 3: break;
		case 4: GL11.glRotatef(-90, 0, 1, 0); break;
		case 5: GL11.glRotatef(90, 0, 1, 0); break;
		}

		renderMachine(machine, machine.getWorldObj().getTotalWorldTime(), interp);
		GL11.glPopMatrix();
	}

	private void renderMachine(TileEntityMachineLithograph machine, long ticks, float interp) {
		// The inventory model has no tile.
		boolean running = machine != null && machine.status == TileEntityMachineLithograph.STATUS_RUNNING;
		boolean beam = machine != null && machine.hasBeam();
		float time = ticks % 120 + interp;
		GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT | GL11.GL_LIGHTING_BIT);
		GL11.glEnable(GL11.GL_LIGHTING);
		GL11.glEnable(GL11.GL_CULL_FACE);
		GL11.glEnable(GL11.GL_ALPHA_TEST);
		GL11.glColor4f(1, 1, 1, 1);
		bindTexture(ResourceManager.lithograph_tex);
		ResourceManager.lithograph.renderPart("Frame");

		float fan = machine == null ? 0 : machine.prevAnim + (machine.anim - machine.prevAnim) * interp;
		renderFan("FanFront", 4.5, fan);
		renderFan("FanBack", -4.5, fan);

		// The carriage runs along the bed. The wafer scans across its cross slide.
		GL11.glPushMatrix();
		double phase = time * Math.PI / 60;
		if(running) GL11.glTranslated(0, 0, Math.sin(phase * 3) * 0.25);
		ResourceManager.lithograph.renderPart("Carriage");
		if(running) GL11.glTranslated(Math.sin(phase) * 0.1875, 0, 0);
		ResourceManager.lithograph.renderPart("Stage");
		GL11.glPopMatrix();

		if(beam || running) {
			float lightX = OpenGlHelper.lastBrightnessX;
			float lightY = OpenGlHelper.lastBrightnessY;
			OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
			GL11.glDisable(GL11.GL_LIGHTING);
			if(beam) renderInternalBeam(machine.beam, ticks);
			if(running) {
				float pulse = (float) (0.85 + 0.15 * Math.sin(phase * 24));
				GL11.glColor3f(1, pulse, pulse);
				ResourceManager.lithograph.renderPart("Plasma");
			}
			OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
			GL11.glEnable(GL11.GL_LIGHTING);
		}

		GL11.glColor4f(1, 1, 1, 1);
		GL11.glEnable(GL11.GL_BLEND);
		GL11.glBlendFunc(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA);
		ResourceManager.lithograph.renderPart("Glass");
		renderTerminal(machine, ticks, running);
		GL11.glPopAttrib();
	}

	private static void renderInternalBeam(EnumWavelengths wavelength, long ticks) {
		GL11.glPushAttrib(GL11.GL_ENABLE_BIT | GL11.GL_DEPTH_BUFFER_BIT | GL11.GL_CURRENT_BIT | GL11.GL_COLOR_BUFFER_BIT);
		for(int i = 1; i < BEAM_PATH.length; i++) renderSection(BEAM_PATH[i - 1], BEAM_PATH[i], wavelength, ticks);
		renderSection(WAFER_BEAM[0], WAFER_BEAM[1], wavelength, ticks);
		GL11.glPopAttrib();
	}

	private static void renderSection(double[] from, double[] to, EnumWavelengths wavelength, long ticks) {
		GL11.glPushMatrix();
		GL11.glTranslated(0, from[0], from[1]);
		RenderFEL.renderBeam(Vec3.createVectorHelper(0, to[0] - from[0], to[1] - from[1]), wavelength, ticks);
		GL11.glPopMatrix();
	}

	private static void renderFan(String part, double z, float anim) {
		GL11.glPushMatrix();
		GL11.glTranslated(0.625, 0, z);
		GL11.glRotated(-anim * 45 % 360D, 0, 1, 0);
		GL11.glTranslated(-0.625, 0, -z);
		ResourceManager.lithograph.renderPart(part);
		GL11.glPopMatrix();
	}

	private void renderTerminal(TileEntityMachineLithograph machine, long ticks, boolean running) {
		float lightX = OpenGlHelper.lastBrightnessX;
		float lightY = OpenGlHelper.lastBrightnessY;
		OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, 240, 240);
		GL11.glDisable(GL11.GL_LIGHTING);
		// The opaque case writes depth. Composite the schematic and the lit paths
		// in order on the same plane, still testing against the world.
		GL11.glDepthMask(false);
		bindTexture(ResourceManager.lithograph_screen_tex);
		ResourceManager.lithograph.renderPart("Screen");

		if(machine != null && (machine.hasBeam() || machine.module.progress > 0)) {
			// 80 x 48 pixels. From the rear, screen right is -X and down is -Y.
			GL11.glPushMatrix();
			GL11.glTranslated(18D / 16, 38D / 16, -86.5D / 16);
			GL11.glScaled(-1D / 64, -1D / 64, 1);
			Tessellator.instance.startDrawingQuads();
			if(machine.hasBeam()) {
				int color = machine.beam.getGuiColor(ticks);
				sprite(0, 0, 80, 0, 48, 32, color);
				if(running) sprite(40, 0, 80, 32, 40, 32, 0xA1FFBB);
			}
			int fill = (int) Math.round(66 * Math.min(1, machine.module.progress));
			if(fill > 0) sprite(7, 38, 0, 48, fill, 3, 0x76D8A3);
			Tessellator.instance.draw();
			GL11.glPopMatrix();
		}
		OpenGlHelper.setLightmapTextureCoords(OpenGlHelper.lightmapTexUnit, lightX, lightY);
	}

	private static void sprite(int x, int y, int u, int v, int w, int h, int color) {
		Tessellator tess = Tessellator.instance;
		tess.setColorOpaque_I(color);
		tess.addVertexWithUV(x, y, 0, u / 128D, v / 64D);
		tess.addVertexWithUV(x, y + h, 0, u / 128D, (v + h) / 64D);
		tess.addVertexWithUV(x + w, y + h, 0, (u + w) / 128D, (v + h) / 64D);
		tess.addVertexWithUV(x + w, y, 0, (u + w) / 128D, v / 64D);
	}

	@Override
	public Item getItemForRenderer() {
		return Item.getItemFromBlock(ModBlocks.machine_lithograph);
	}

	@Override
	public IItemRenderer getRenderer() {
		return new ItemRenderBase() {
			@Override
			public void renderInventory() {
				GL11.glTranslated(0, 2.3, 0);
				GL11.glScaled(3.2, 3.2, 3.2);
				GL11.glRotated(20, 0, 1, 0);
			}

			@Override
			public void renderCommonWithStack(ItemStack item) {
				GL11.glScaled(0.5, 0.5, 0.5);
				GL11.glTranslated(0, -2, 0);
				GL11.glRotated(70, 0, 1, 0);
				renderMachine(null, 0, 0);
			}
		};
	}
}
