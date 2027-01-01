package com.hbm.render.tileentity;

import org.lwjgl.opengl.GL11;

import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.main.ResourceManager;
import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.tileentity.machine.TileEntityCondenser;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump.PumpState;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKMimic;
import com.hbm.util.BobMathUtil;
import com.hbm.util.i18n.I18nUtil;

import net.minecraft.client.renderer.Tessellator;
import net.minecraft.tileentity.TileEntity;

public class RenderRBMKMimic extends RenderRBMKPanel {

	private static final double PIXEL = 1 / 16D;
	private static final int OUTLINE = 0x232323;
	/** Same order as the colors of the panel, close to the colors of the real pipes */
	private static final int[] LINES = {0x2f36c8, 0xd0d0d0, 0x8a9ec8, 0x445772, 0x3a70c8, 0xb08c32};
	private static final int OFF = 0x808080;

	@Override
	protected void renderPanel(TileEntity te, float interp) {
		TileEntityRBMKMimic mimic = (TileEntityRBMKMimic) te;
		this.renderPipes(mimic);
		if(!mimic.hasTarget) return;

		switch(mimic.type) {
		case TURBINE: {
			TileEntityChungus turbine = (TileEntityChungus) mimic.mirror;
			boolean output = turbine.synced || turbine.classic;
			boolean stopped = turbine.tripped || turbine.damaged;
			symbol(1);
			state(stopped ? RED : output && turbine.powerBuffer > 0 ? GREEN : turbine.rpm > 10 ? YELLOW : OFF, stopped);
			value(output ? BobMathUtil.getShortNumber(turbine.powerBuffer) : "" + Math.round(turbine.rpm), "turbine", output ? "output" : "rpm");
			break;
		}
		case DRUM: {
			TileEntitySteamDrum drum = (TileEntitySteamDrum) mimic.mirror;
			window(getShare(drum.water), 6, 4, 4, 3);
			symbol(0);
			state(drum.safetyValve || getShare(drum.water) < 0.2 ? RED : GREEN, drum.safetyValve);
			value("" + Math.round(drum.getPressure() * 100), "drum", "bar");
			break;
		}
		case PUMP: {
			TileEntityCirculationPump pump = (TileEntityCirculationPump) mimic.mirror;
			symbol(2);
			state(pump.state == PumpState.RUNNING ? GREEN : pump.speed > 0 ? YELLOW : RED, pump.state == PumpState.NOPOWER);
			value("" + pump.flow, "pump", "flow");
			break;
		}
		case DEAERATOR: {
			TileEntityDeaerator deaerator = (TileEntityDeaerator) mimic.mirror;
			window(getShare(deaerator.feedwater), 6, 6, 4, 2);
			symbol(3);
			state(deaerator.noSteam ? YELLOW : GREEN, deaerator.noSteam);
			value("" + Math.round(deaerator.temperature), "deaerator", "celsius");
			break;
		}
		case EMERGENCY: {
			TileEntityEmergencyTank tank = (TileEntityEmergencyTank) mimic.mirror;
			for(int i = 0; i < 3; i++) window(getShare(tank.store), 2 + i * 5, 2, 2, 7);
			symbol(4);
			state(tank.open ? RED : tank.armed ? GREEN : YELLOW, tank.open);
			value("" + Math.round(tank.getPressure() * 100), "emergency", "bar");
			break;
		}
		case TOWER: {
			FluidTank hotwell = ((TileEntityCondenser) mimic.mirror).tanks[1];
			window(getShare(hotwell), 3, 8, 10, 2);
			symbol(5);
			state(getShare(hotwell) > 0.9 ? RED : GREEN, getShare(hotwell) > 0.9);
			value("" + (int) (getShare(hotwell) * 100), "tower", "percent");
			break;
		}
		case REACTOR: {
			boolean danger = mimic.reactor.water < 0.5F || mimic.reactor.temperature > 800;
			rect(0.014, 3 * PIXEL, 1 - PIXEL, 10 * PIXEL, 9 * PIXEL, getHeatColor(mimic.reactor.temperature));
			symbol(6);
			state(danger ? RED : mimic.reactor.temperature > 100 ? GREEN : OFF, danger);
			value("" + mimic.reactor.temperature, "reactor", "celsius");
			break;
		}
		default: label(I18nUtil.resolveKey("plant.panel.nosignal"), 0.02, 0.5, 0, 0.8, 0.0125F, RED, true); break;
		}
	}

	private void renderPipes(TileEntityRBMKMimic mimic) {
		int[] lines = {mimic.getConnection(-1, 0), mimic.getConnection(1, 0), mimic.getConnection(0, 1), mimic.getConnection(0, -1)};
		boolean center = !mimic.hasTarget;

		// outline first, so that the lines join without a seam
		for(int i = 0; i < 2; i++) {
			double x = 0.004 + i * 0.004, w = (2 - i) * PIXEL;
			if(center) rect(x, 0.5 - w, 0.5 + w, w * 2, w * 2, i == 0 ? OUTLINE : LINES[mimic.color]);
			if(lines[0] >= 0) rect(x, 0, 0.5 + w, 0.5, w * 2, i == 0 ? OUTLINE : LINES[lines[0]]);
			if(lines[1] >= 0) rect(x, 0.5, 0.5 + w, 0.5, w * 2, i == 0 ? OUTLINE : LINES[lines[1]]);
			if(lines[2] >= 0) rect(x, 0.5 - w, 1, w * 2, 0.5, i == 0 ? OUTLINE : LINES[lines[2]]);
			if(lines[3] >= 0) rect(x, 0.5 - w, 0.5, w * 2, 0.5, i == 0 ? OUTLINE : LINES[lines[3]]);
		}
	}

	private static void rect(double x, double left, double top, double width, double height, int color) {
		GL11.glDisable(GL11.GL_TEXTURE_2D);
		Tessellator tess = Tessellator.instance;
		tess.startDrawingQuads();
		tess.setNormal(1F, 0F, 0F);
		tess.setColorOpaque_I(color);
		quad(tess, x, left, top, width, height, 0, 0, 0, 0);
		tess.draw();
		GL11.glEnable(GL11.GL_TEXTURE_2D);
	}

	private void symbol(int index) {
		GL11.glColor3f(1F, 1F, 1F);
		this.bindTexture(ResourceManager.rbmk_mimic_tex);
		Tessellator tess = Tessellator.instance;
		tess.startDrawingQuads();
		tess.setNormal(1F, 0F, 0F);
		quad(tess, 0.024, 0, 1, 1, 1, index / 8D, 0, (index + 1) / 8D, 1);
		tess.draw();
	}

	/** Level behind a gap in the symbol, position in pixels */
	private static void window(double share, int x, int y, int w, int h) {
		rect(0.014, x * PIXEL, 1 - y * PIXEL, w * PIXEL, h * PIXEL, OUTLINE);
		if(share > 0) rect(0.019, x * PIXEL, 1 - (y + h - share * h) * PIXEL, w * PIXEL, share * h * PIXEL, LINES[0]);
	}

	private static int getHeatColor(int temperature) {
		return temperature < 100 ? 0x888888 : temperature < 400 ? 0xc8a032 : temperature < 800 ? 0xc86e28 : 0xb02018;
	}

	private void state(int color, boolean warning) {
		lamp(color, color != OFF && (!warning || blink()), 0.94, -0.44, 0.3);
	}

	private void value(String value, String name, String unit) {
		numitron(value, 0.205, 0, 0.6);
		label(I18nUtil.resolveKey("plant.panel." + name) + ", " + I18nUtil.resolveKey("plant.panel.unit." + unit), 0.01, 0.05, 0, 0.96, 0.0095F, TEXT, true);
	}
}
