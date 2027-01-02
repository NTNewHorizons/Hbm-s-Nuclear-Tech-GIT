package com.hbm.tileentity.machine.rbmk;

import java.util.Locale;

import com.hbm.tileentity.machine.TileEntityChungus;
import com.hbm.tileentity.machine.TileEntityCondenser;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump;
import com.hbm.tileentity.machine.plant.TileEntityCirculationPump.PumpState;
import com.hbm.tileentity.machine.plant.TileEntityDeaerator;
import com.hbm.tileentity.machine.plant.TileEntityEmergencyTank;
import com.hbm.tileentity.machine.plant.TileEntitySteamDrum;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKLinkedPanel.PanelType;

import net.minecraft.tileentity.TileEntity;

/** The six alarm windows that an annunciator shows for each kind of machine */
public enum PlantAlarms {

	TURBINE_TRIP(PanelType.TURBINE, true), TURBINE_VIBRATION(PanelType.TURBINE, false), TURBINE_VACUUM(PanelType.TURBINE, true),
	TURBINE_HIGHPRESSURE(PanelType.TURBINE, false), TURBINE_LOWPRESSURE(PanelType.TURBINE, false), TURBINE_OFFLINE(PanelType.TURBINE, false),

	DRUM_LOWLEVEL(PanelType.DRUM, true), DRUM_HIGHLEVEL(PanelType.DRUM, false), DRUM_SAFETYVALVE(PanelType.DRUM, true),
	DRUM_HIGHPRESSURE(PanelType.DRUM, false), DRUM_OVERLOAD(PanelType.DRUM, false), DRUM_NOFEED(PanelType.DRUM, false),

	PUMP_NOPOWER(PanelType.PUMP, true), PUMP_LOWSUCTION(PanelType.PUMP, true), PUMP_LOWRESERVE(PanelType.PUMP, false), PUMP_STOPPED(PanelType.PUMP, false),

	DEAERATOR_LOWRESERVE(PanelType.DEAERATOR, true), DEAERATOR_NOSTEAM(PanelType.DEAERATOR, false), DEAERATOR_NOWATER(PanelType.DEAERATOR, false), DEAERATOR_LOWTEMP(PanelType.DEAERATOR, false),

	EMERGENCY_OPEN(PanelType.EMERGENCY, true), EMERGENCY_LOWWATER(PanelType.EMERGENCY, false), EMERGENCY_LOWNITROGEN(PanelType.EMERGENCY, false), EMERGENCY_DISARMED(PanelType.EMERGENCY, false),

	TOWER_OVERLOAD(PanelType.TOWER, true), TOWER_HOTWELLHIGH(PanelType.TOWER, false),

	REACTOR_LOWLEVEL(PanelType.REACTOR, true), REACTOR_TEMPERATURE(PanelType.REACTOR, true), REACTOR_RELIEF(PanelType.REACTOR, true),
	REACTOR_PRESSURE(PanelType.REACTOR, false), REACTOR_VOID(PanelType.REACTOR, false), REACTOR_XENON(PanelType.REACTOR, false);

	public static final int WINDOWS = 6;

	public final PanelType type;
	/** Critical alarms are red and have a louder sound */
	public final boolean critical;

	private PlantAlarms(PanelType type, boolean critical) {
		this.type = type;
		this.critical = critical;
	}

	public String getKey() {
		return "plant.alarm." + this.name().toLowerCase(Locale.US);
	}

	public static PlantAlarms get(PanelType type, int window) {
		for(PlantAlarms alarm : values()) if(alarm.type == type && window-- == 0) return alarm;
		return null;
	}

	public boolean isActive(TileEntity tile, ReactorState reactor) {
		switch(type) {
		case TURBINE: {
			TileEntityChungus turbine = (TileEntityChungus) tile;
			if(turbine.classic) return false;
			switch(this) {
			case TURBINE_TRIP: return turbine.tripped || turbine.damaged;
			case TURBINE_VIBRATION: return turbine.vibration > TileEntityChungus.TRIP_VIBRATION * 0.66D;
			case TURBINE_VACUUM: return turbine.getVacuum() < 0.5D;
			case TURBINE_HIGHPRESSURE: return turbine.getPressure() > 0.9D;
			case TURBINE_LOWPRESSURE: return turbine.synced && turbine.getPressure() < TileEntityChungus.LOW_PRESSURE;
			default: return !turbine.synced;
			}
		}
		case DRUM: {
			TileEntitySteamDrum drum = (TileEntitySteamDrum) tile;
			double level = (double) drum.water.getFill() / drum.water.getMaxFill();
			switch(this) {
			case DRUM_LOWLEVEL: return level < 0.2D;
			case DRUM_HIGHLEVEL: return level > 0.95D;
			case DRUM_SAFETYVALVE: return drum.safetyValve;
			case DRUM_HIGHPRESSURE: return drum.getPressure() > 0.85D;
			case DRUM_OVERLOAD: return drum.mix.getFill() > drum.mix.getMaxFill() * 0.8D;
			default: return level < 0.55D && drum.feedwater.getFill() + drum.coldWater.getFill() <= 0;
			}
		}
		case PUMP: {
			TileEntityCirculationPump pump = (TileEntityCirculationPump) tile;
			switch(this) {
			case PUMP_NOPOWER: return pump.state == PumpState.NOPOWER;
			case PUMP_LOWSUCTION: return pump.speed > 0.5D && pump.input.getFill() < TileEntityCirculationPump.maxFlow / 4;
			case PUMP_LOWRESERVE: return pump.power < pump.getMaxPower() / 2;
			default: return pump.state == PumpState.OFF || pump.state == PumpState.REDSTONE;
			}
		}
		case DEAERATOR: {
			TileEntityDeaerator deaerator = (TileEntityDeaerator) tile;
			switch(this) {
			case DEAERATOR_LOWRESERVE: return deaerator.feedwater.getFill() < deaerator.feedwater.getMaxFill() * 0.2D;
			case DEAERATOR_NOSTEAM: return deaerator.noSteam;
			case DEAERATOR_NOWATER: return deaerator.water.getFill() < deaerator.water.getMaxFill() * 0.05D;
			default: return deaerator.temperature < 80D;
			}
		}
		case EMERGENCY: {
			TileEntityEmergencyTank tank = (TileEntityEmergencyTank) tile;
			switch(this) {
			case EMERGENCY_OPEN: return tank.open;
			case EMERGENCY_LOWWATER: return tank.store.getFill() < tank.store.getMaxFill() * 0.5D;
			case EMERGENCY_LOWNITROGEN: return tank.getPressure() < 0.7D;
			default: return !tank.armed;
			}
		}
		case TOWER: {
			TileEntityCondenser tower = (TileEntityCondenser) tile;
			if(this == TOWER_OVERLOAD) return tower.tanks[0].getFill() > tower.tanks[0].getMaxFill() * 0.95D;
			return tower.tanks[1].getFill() > tower.tanks[1].getMaxFill() * 0.9D;
		}
		case REACTOR:
			switch(this) {
			case REACTOR_LOWLEVEL: return reactor.channels > 0 && reactor.water < 0.5F;
			case REACTOR_TEMPERATURE: return reactor.temperature > 800;
			case REACTOR_RELIEF: return reactor.venting > 0;
			case REACTOR_PRESSURE: return reactor.pressure > 0.85F;
			case REACTOR_VOID: return reactor.voids > 0.2F;
			default: return reactor.xenon > 0.5F;
			}
		default: return false;
		}
	}
}
