package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.main.ResourceManager;
import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.tileentity.machine.TileEntityCondenser;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump.PumpState;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKPlantPanel;
import com.hbm.util.BobMathUtil;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.tileentity.TileEntity;

public class RenderRBMKPlantPanel extends RenderRBMKPanel {

	private static final double UPPER = 0.8125;
	private static final double LOWER = 0.3125;

	@Override
	protected void renderPanel(TileEntity te, float interp) {
		TileEntityRBMKPlantPanel panel = (TileEntityRBMKPlantPanel) te;

		switch(panel.type) {
		case TURBINE: renderTurbine((TileEntityChungus) panel.mirror, panel.lastPhase + (panel.phase - panel.lastPhase) * interp); break;
		case DRUM: {
			TileEntitySteamDrum drum = (TileEntitySteamDrum) panel.mirror;
			readout(BobMathUtil.getShortNumber(drum.feedFlow), "drum", "flow");
			gauge(getShare(drum.water) / 0.9, "level", 0.25);
			gauge(drum.getPressure() / 0.9, "pressure", -0.25);
			lamp(RED, drum.safetyValve && blink(), LOWER, 0, 0.35);
			break;
		}
		case PUMP: {
			TileEntityCirculationPump pump = (TileEntityCirculationPump) panel.mirror;
			boolean running = pump.state == PumpState.RUNNING;
			readout("" + pump.flow, "pump", "flow");
			gauge(pump.speed, "speed", 0.25);
			indicator(GREEN, running, new String[] {I18nUtil.resolveKey("plant.panel.on")}, LOWER + 0.03, -0.25);
			label(running ? "" : I18nUtil.resolveKey("plant.panel.off"), 0.01, 0.0625, -0.25, 0.4, 0.0125F, pump.state == PumpState.NOPOWER && blink() ? YELLOW : RED, true);
			break;
		}
		case DEAERATOR: {
			TileEntityDeaerator deaerator = (TileEntityDeaerator) panel.mirror;
			readout("" + Math.round(deaerator.temperature), "deaerator", "celsius");
			gauge(getShare(deaerator.feedwater), "level", 0.25);
			gauge(deaerator.temperature / 110D, "temperature", -0.25);
			lamp(deaerator.noSteam ? YELLOW : GREEN, !deaerator.noSteam || blink(), LOWER, 0, 0.35);
			break;
		}
		case EMERGENCY: {
			TileEntityEmergencyTank tank = (TileEntityEmergencyTank) panel.mirror;
			readout(BobMathUtil.getShortNumber(tank.store.getFill()), "emergency", "amount");
			gauge(getShare(tank.store), "level", 0.25);
			gauge(tank.getPressure(), "nitrogen", -0.25);
			lamp(tank.open ? RED : tank.armed ? GREEN : YELLOW, !tank.open || blink(), LOWER, 0, 0.35);
			break;
		}
		case TOWER: {
			TileEntityCondenser tower = (TileEntityCondenser) panel.mirror;
			readout(BobMathUtil.getShortNumber(tower.tanks[1].getFill()), "tower", "amount");
			gauge(getShare(tower.tanks[1]) / 0.9, "hotwell", 0.25);
			gauge(getShare(tower.tanks[0]) / 0.9, "load", -0.25);
			lamp(getShare(tower.tanks[1]) > 0.9 ? RED : GREEN, getShare(tower.tanks[1]) <= 0.9 || blink(), LOWER, 0, 0.35);
			break;
		}
		case REACTOR: {
			boolean danger = panel.reactor.water < 0.5F || panel.reactor.temperature > 800;
			readout("" + panel.reactor.temperature, "reactor", "celsius");
			gauge(panel.reactor.water, "water", 0.25);
			gauge(panel.reactor.pressure / 0.9, "pressure", -0.25);
			lamp(danger ? RED : GREEN, !danger || blink(), LOWER, 0, 0.35);
			break;
		}
		default: label(I18nUtil.resolveKey(panel.hasTarget ? "plant.panel.nosignal" : "plant.panel.unlinked"), 0.5, 0, 0.8); break;
		}
	}

	private void renderTurbine(TileEntityChungus turbine, double phase) {
		boolean stopped = turbine.tripped || turbine.damaged;
		boolean output = turbine.classic || turbine.synced;
		numitron(output ? BobMathUtil.getShortNumber(turbine.powerBuffer) : "" + Math.round(turbine.rpm), UPPER, 0, 1);
		if(stopped) label(I18nUtil.resolveKey("plant.panel.tripped"), 0.01, 0.5625, 0, 0.8, 0.0125F, blink() ? RED : 0x600000, true);
		else label(getTitle("turbine", output ? "output" : "rpm"), 0.5625, 0, 0.8);
		if(turbine.classic) return;

		gauge(turbine.vibration / TileEntityChungus.TRIP_VIBRATION, LOWER, 0.325);
		gauge(turbine.getPressure() / 0.9, LOWER, -0.325);
		label(I18nUtil.resolveKey("plant.panel.vibration"), 0.0625, 0.325, 0.3);
		label(I18nUtil.resolveKey("plant.panel.pressure"), 0.0625, -0.325, 0.3);

		boolean active = !turbine.synced && turbine.rpm > 2500D;
		label(I18nUtil.resolveKey("plant.panel.sync"), 0.01, 0.0625, 0, 0.3, 0.0125F, active && Math.abs(turbine.phase) <= 15 ? YELLOW : TEXT, true);
		socket(LOWER, 0);

		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_synchroscope_tex);
		if(turbine.synced) {
			RenderArcFurnace.fullbright(true);
			GL11.glEnable(GL11.GL_LIGHTING);
		}
		Tessellator tess = Tessellator.instance;
		tess.startDrawingQuads();
		tess.setNormal(1F, 0F, 0F);
		quad(tess, 0.0635, 0.375, LOWER + 0.125, 0.25, 0.25, 0, 0, 1, 1);
		tess.draw();

		GL11.glPushMatrix();
		GL11.glTranslated(0, LOWER, 0);
		GL11.glRotated(turbine.synced ? 0D : active ? phase : 180D, -1, 0, 0);
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		tess.startDrawingQuads();
		tess.setNormal(1F, 0F, 0F);
		tess.setColorOpaque_I(0xa00000);
		tess.addVertex(0.07, -0.035, 0.0125);
		tess.addVertex(0.07, -0.035, -0.0125);
		tess.addVertex(0.07, 0.1, -0.004);
		tess.addVertex(0.07, 0.1, 0.004);
		tess.draw();
		GL11.glEnable(GL11.GL_TEXTURE_2D);
		GL11.glPopMatrix();
		if(turbine.synced) RenderArcFurnace.fullbright(false);
	}

	private static String getTitle(String name, String unit) {
		return I18nUtil.resolveKey("plant.panel." + name) + ", " + I18nUtil.resolveKey("plant.panel.unit." + unit);
	}

	private void readout(String value, String name, String unit) {
		numitron(value, UPPER, 0, 1);
		label(getTitle(name, unit), 0.5625, 0, 0.8);
	}

	private void gauge(double value, String key, double z) {
		gauge(value, LOWER, z);
		label(I18nUtil.resolveKey("plant.panel." + key), 0.0625, z, 0.4);
	}
}
