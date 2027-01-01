package com.hbm.render.tileentity;

import java.util.Locale;

import com.hbm.tileentity.machine.rbmk.PlantAlarms;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKAnnunciator;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKLinkedPanel.PanelType;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.tileentity.TileEntity;

public class RenderRBMKAnnunciator extends RenderRBMKPanel {

	@Override
	protected void renderPanel(TileEntity te, float interp) {
		TileEntityRBMKAnnunciator panel = (TileEntityRBMKAnnunciator) te;

		if(panel.type == PanelType.NONE) {
			label(I18nUtil.resolveKey(panel.hasTarget ? "plant.panel.nosignal" : "plant.panel.unlinked"), 0.5, 0, 0.8);
			return;
		}

		long time = System.currentTimeMillis();
		for(int i = 0; i < PlantAlarms.WINDOWS; i++) {
			PlantAlarms alarm = PlantAlarms.get(panel.type, i);
			if(alarm == null) continue;
			byte state = panel.windows[i];
			boolean lit = state == TileEntityRBMKAnnunciator.ACKNOWLEDGED || (state == TileEntityRBMKAnnunciator.NEW && time % 300 < 150) || (state == TileEntityRBMKAnnunciator.CLEARED && time % 1600 < 800);
			indicator(alarm.critical ? RED : YELLOW, lit, I18nUtil.resolveKey(alarm.getKey()).split("\\|"), 0.84 - i / 2 * 0.28, i % 2 * -0.48 + 0.24);
		}
		label(I18nUtil.resolveKey("plant.panel." + panel.type.name().toLowerCase(Locale.US)), 0.07, 0, 0.8);
	}
}
