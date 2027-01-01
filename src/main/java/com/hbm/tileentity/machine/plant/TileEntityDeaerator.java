package com.hbm.tileentity.machine.plant;

import java.io.IOException;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.util.BobMathUtil;
import com.hbm.util.EnumUtil;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.energymk2.IEnergyReceiverMK2.ConnectionPriority;
import api.hbm.redstoneoverradio.IRORInteractive;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

public class TileEntityDeaerator extends TileEntityPlantMachine {

	public static final double TEMP_COLD = 20D;
	public static final double TEMP_HOT = 105D;
	/** mB of water heated by steam made of 1mB of water */
	public static final int WATER_PER_STEAM = 25;

	public static int waterTankSize = 100_000;
	public static int feedwaterTankSize = 200_000;
	public static int maxFlow = 5_000;
	public static int coldFlow = 100;

	public FluidTank water;
	public FluidTank steam;
	public FluidTank feedwater;
	protected FluidTank[] receiving;
	protected FluidTank[] sending;
	protected FluidTank[] all;

	public SteamGrade grade = SteamGrade.STEAM;
	public double temperature = TEMP_COLD;
	public int flow;
	public boolean noSteam;
	public boolean enabled = true;

	public TileEntityDeaerator() {
		this.water = new FluidTank(Fluids.WATER, waterTankSize);
		this.steam = new FluidTank(grade.steam(), getSteamTankSize());
		this.feedwater = new FluidTank(Fluids.FEEDWATER, feedwaterTankSize);
		this.receiving = new FluidTank[] {water, steam};
		this.sending = new FluidTank[] {feedwater};
		this.all = new FluidTank[] {water, steam, feedwater};
	}

	protected int getSteamTankSize() {
		return Math.max(1_000, (int) Math.round(maxFlow / WATER_PER_STEAM * grade.perWater * 20));
	}

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;

		this.updatePorts();
		this.process();
		this.saveIfChanged(temperature);
		this.networkPackNT(50);
	}

	protected void process() {
		// smallest amounts that come out as whole mB
		int batchDry = grade == SteamGrade.ULTRA ? 10 : 1;
		int batchWater = batchDry * WATER_PER_STEAM;
		int batchSteam = (int) Math.round(batchDry * grade.perWater);

		int room = feedwater.getMaxFill() - feedwater.getFill();
		int wanted = Math.min(Math.min(maxFlow, water.getFill()) / batchWater, room / (batchWater + batchDry));
		int hot = steam.getFill() / batchSteam;
		int batches = Math.min(wanted, hot);
		this.noSteam = hot <= 0;

		if(!enabled) {
			this.flow = 0;
		} else if(noSteam) {
			this.flow = Math.min(coldFlow, Math.min(water.getFill(), room));
			feedwater.setFill(feedwater.getFill() + flow);
		} else {
			this.flow = batches * batchWater;
			steam.setFill(steam.getFill() - batches * batchSteam);
			feedwater.setFill(feedwater.getFill() + batches * (batchWater + batchDry));
		}
		water.setFill(water.getFill() - flow);

		double target = noSteam || !enabled ? TEMP_COLD : TEMP_COLD + (TEMP_HOT - TEMP_COLD) * (wanted > 0 ? (double) batches / wanted : 1D);
		this.temperature += (target - temperature) * 0.02D;
		if(Math.abs(target - temperature) < 0.05D) this.temperature = target;
	}

	public void setGrade(SteamGrade grade) {
		if(this.grade == grade) return;
		this.grade = grade;
		steam.setTankType(grade.steam());
		steam.changeTankSize(getSteamTankSize());
		this.markChanged();
	}

	@Override
	public boolean onScrewdriver(EntityPlayer player) {
		this.setGrade(grade.next());
		this.sendGradeMessage(player, grade);
		return true;
	}

	@Override
	protected void addStateOverlay(List<String> text) {
		text.add(I18nUtil.resolveKey("plant.deaerator.reserve", "" + getPercent(feedwater)));
		text.add(I18nUtil.resolveKey("plant.flow", BobMathUtil.format(flow)));
		text.add(I18nUtil.resolveKey("plant.temperature", "" + Math.round(temperature)));
		if(!enabled) text.add(EnumChatFormatting.RED + I18nUtil.resolveKey("plant.off"));
		else if(noSteam) text.add(EnumChatFormatting.RED + I18nUtil.resolveKey("plant.deaerator.nosteam"));
	}

	/** Gets its heating steam before the turbines, a valve that is open too far would starve the whole plant of feedwater otherwise */
	@Override public ConnectionPriority getFluidPriority() { return ConnectionPriority.HIGH; }
	@Override public FluidTank[] getReceivingTanks() { return receiving; }
	@Override public FluidTank[] getSendingTanks() { return sending; }
	@Override public FluidTank[] getAllTanks() { return all; }

	@Override
	public String[] getFunctionInfo() {
		return RORFluidUtil.addFixedTankInfo(new String[] {
				PREFIX_VALUE + "level",
				PREFIX_VALUE + "flow",
				PREFIX_VALUE + "temperature",
				PREFIX_VALUE + "nosteam",
				PREFIX_VALUE + "enabled",
				PREFIX_VALUE + "grade",
				PREFIX_FUNCTION + "setgrade" + NAME_SEPARATOR + "grade (0-3)",
				PREFIX_FUNCTION + "setenabled" + NAME_SEPARATOR + "bool"
		}, "water", "steam", "feedwater");
	}

	@Override
	public String provideRORValue(String name) {
		if((PREFIX_VALUE + "level").equals(name)) return "" + getPercent(feedwater);
		if((PREFIX_VALUE + "flow").equals(name)) return "" + flow;
		if((PREFIX_VALUE + "temperature").equals(name)) return "" + Math.round(temperature);
		if((PREFIX_VALUE + "nosteam").equals(name)) return noSteam ? "1" : "0";
		if((PREFIX_VALUE + "enabled").equals(name)) return enabled ? "1" : "0";
		if((PREFIX_VALUE + "grade").equals(name)) return "" + grade.ordinal();
		String value = RORFluidUtil.getFixedTankValue(name, "water", water);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "steam", steam);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "feedwater", feedwater);
		return value;
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if((PREFIX_FUNCTION + "setgrade").equals(name) && params.length > 0) this.setGrade(parseGrade(params[0]));
		if((PREFIX_FUNCTION + "setenabled").equals(name) && params.length > 0) {
			this.enabled = IRORInteractive.parseBool(params[0]);
			this.markChanged();
		}
		return null;
	}

	@Override
	public String getConfigName() {
		return "deaerator";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		waterTankSize = IConfigurableMachine.grab(obj, "I:waterTankSize", waterTankSize);
		feedwaterTankSize = IConfigurableMachine.grab(obj, "I:feedwaterTankSize", feedwaterTankSize);
		maxFlow = IConfigurableMachine.grab(obj, "I:maxFlow", maxFlow);
		coldFlow = IConfigurableMachine.grab(obj, "I:maxFlowWithoutSteam", coldFlow);
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("I:waterTankSize").value(waterTankSize);
		writer.name("I:feedwaterTankSize").value(feedwaterTankSize);
		writer.name("I:maxFlow").value(maxFlow);
		writer.name("I:maxFlowWithoutSteam").value(coldFlow);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.grade = EnumUtil.grabEnumSafely(SteamGrade.class, nbt.getByte("grade"));
		this.temperature = Math.max(TEMP_COLD, nbt.getDouble("temperature"));
		this.enabled = !nbt.getBoolean("disabled");
		water.readFromNBT(nbt, "water");
		steam.readFromNBT(nbt, "steam");
		feedwater.readFromNBT(nbt, "feedwater");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setByte("grade", (byte) grade.ordinal());
		nbt.setDouble("temperature", temperature);
		nbt.setBoolean("disabled", !enabled);
		water.writeToNBT(nbt, "water");
		steam.writeToNBT(nbt, "steam");
		feedwater.writeToNBT(nbt, "feedwater");
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(FluidTank tank : all) tank.serialize(buf);
		buf.writeInt(flow);
		buf.writeFloat((float) temperature);
		buf.writeBoolean(noSteam);
		buf.writeBoolean(enabled);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(FluidTank tank : all) tank.deserialize(buf);
		this.flow = buf.readInt();
		this.temperature = buf.readFloat();
		this.noSteam = buf.readBoolean();
		this.enabled = buf.readBoolean();
	}
}
