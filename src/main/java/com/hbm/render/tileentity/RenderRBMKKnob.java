package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.main.ResourceManager;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKKnob;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKKnob.KnobUnit;

import net.minecraft.tileentity.TileEntity;

public class RenderRBMKKnob extends RenderRBMKPanel {

	@Override
	protected void renderPanel(TileEntity te, float interp) {
		TileEntityRBMKKnob panel = (TileEntityRBMKKnob) te;

		for(int i = 0; i < TileEntityRBMKKnob.UNITS; i++) {
			KnobUnit unit = panel.units[i];
			if(!unit.active) continue;

			double y = i / 2 * -0.5 + 0.8125;
			double z = i % 2 * -0.5 + 0.25;
			socket(y, z);

			GL11.glPushMatrix();
			GL11.glTranslated(0, y, z);
			GL11.glRotated(unit.lastAngle + (unit.angle - unit.lastAngle) * interp, -1, 0, 0);
			GL11.glColor3f(1F, 1F, 1F);
			this.bindTexture(ResourceManager.rbmk_knob_tex);
			ResourceManager.rbmk_knob.renderAll();
			GL11.glPopMatrix();

			label("-", 0.01, y, z + 0.2, 0.1, 0.0125F, unit.direction < 0 ? YELLOW : TEXT, true);
			label("+", 0.01, y, z - 0.2, 0.1, 0.0125F, unit.direction > 0 ? YELLOW : TEXT, true);
			label((unit.label.isEmpty() ? "" : unit.label + " ") + unit.getValueText(), y - 0.25, z, 0.45);
		}
	}
}
