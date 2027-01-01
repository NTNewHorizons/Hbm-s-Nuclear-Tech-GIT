package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.main.ResourceManager;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKSwitch;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKSwitch.SwitchUnit;

import net.minecraft.tileentity.TileEntity;

public class RenderRBMKSwitch extends RenderRBMKPanel {

	private static final int[] COLORS = {GREEN, YELLOW, RED};

	@Override
	protected void renderPanel(TileEntity te, float interp) {
		TileEntityRBMKSwitch panel = (TileEntityRBMKSwitch) te;

		for(int i = 0; i < TileEntityRBMKSwitch.UNITS; i++) {
			SwitchUnit unit = panel.units[i];
			if(!unit.active) continue;
			double z = i * -0.5 + 0.25;

			GL11.glPushMatrix();
			GL11.glTranslated(0, 0, z - 0.04);
			GL11.glColor3f(1F, 1F, 1F);
			this.bindTexture(ResourceManager.rbmk_lever_tex);
			ResourceManager.rbmk_lever.renderPart("Base");
			GL11.glTranslated(0.125, 0.5625, 0);
			GL11.glRotated(-90 * (unit.lastAngle + (unit.angle - unit.lastAngle) * interp), 0, 0, 1);
			GL11.glTranslated(-0.125, -0.5625, 0);
			ResourceManager.rbmk_lever.renderPart("Lever");
			GL11.glPopMatrix();

			for(int j = 0; j < 3; j++) lamp(COLORS[j], unit.position == j, 0.8125 - j * 0.25, z + 0.205, 0.25);
			label(unit.label, 0.0625, z, 0.4);
		}
	}
}
