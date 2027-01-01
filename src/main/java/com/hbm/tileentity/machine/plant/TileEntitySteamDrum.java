package com.hbm.tileentity.machine.plant;

import java.io.IOException;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.handler.threading.PacketThreading;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.packet.toclient.AuxParticlePacketNT;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.util.BobMathUtil;
import com.hbm.util.EnumUtil;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.i18n.I18nUtil;

import cpw.mods.fml.common.network.NetworkRegistry.TargetPoint;
import io.netty.buffer.ByteBuf;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;

public class TileEntitySteamDrum extends TileEntityPlantMachine {

	public static int mixTankSize = 64_000;
	public static int waterTankSize = 200_000;
	public static int feedTankSize = 20_000;
	public static int steamTankSize = 32_000;
	public static int maxFeed = 20_000;
	/** mB of mixture per tick, big reactors need several drums */
	public static int maxMix = 5_000;
	/** mB of water per tick that leave through the open safety valves as steam */
	public static int safetyValveFlow = 2_500;
	public static double setpoint = 0.6D;
	public static double chillPerWater = 0.1D;
	public static double maxChillShare = 0.5D;

	/** The drum only gives away steam above this pressure, which keeps the reactor at its working pressure */
	public static double workingPressure = 0.6D;

	public FluidTank mix;
	public FluidTank feedwater;
	public FluidTank coldWater;
	public FluidTank steam;
	public FluidTank water;
	protected FluidTank[] receiving;
	protected FluidTank[] sending;
	protected FluidTank[] all;

	public SteamGrade grade = SteamGrade.STEAM;
	/** Steam that still has to condense to heat up the cold water, in mB of water */
	public double chill;
	public int mixFlow;
	public int steamFlow;
	public int feedFlow;
	public int condensed;
	public boolean safetyValve;
	private int ventDelay;

	public TileEntitySteamDrum() {
		this.mix = new FluidTank(grade.mix(), mixTankSize);
		this.feedwater = new FluidTank(Fluids.FEEDWATER, feedTankSize);
		this.coldWater = new FluidTank(Fluids.WATER, feedTankSize);
		this.steam = new FluidTank(grade.steam(), getSteamTankSize());
		this.water = new FluidTank(Fluids.WATER, waterTankSize);
		this.receiving = new FluidTank[] {mix, feedwater, coldWater};
		this.sending = new FluidTank[] {steam, water};
		this.all = new FluidTank[] {mix, feedwater, coldWater, steam, water};
	}

	protected int getSteamTankSize() {
		return Math.max(3_200, (int) Math.round(steamTankSize * grade.perWater));
	}

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;

		this.updatePorts();
		this.refill();
		this.separate();
		this.updateSafetyValve();
		this.saveIfChanged(chill);
		this.networkPackNT(50);
	}

	protected void refill() {
		int room = Math.min(maxFeed, (int) (water.getMaxFill() * setpoint) - water.getFill());
		int hot = Math.max(0, Math.min(room, feedwater.getFill()));
		int cold = Math.max(0, Math.min(room - hot, coldWater.getFill()));
		this.feedFlow = hot + cold;
		if(feedFlow <= 0) return;

		feedwater.setFill(feedwater.getFill() - hot);
		coldWater.setFill(coldWater.getFill() - cold);
		water.setFill(water.getFill() + feedFlow);
		this.chill += cold * chillPerWater;
	}

	protected void separate() {
		this.mixFlow = this.steamFlow = this.condensed = 0;

		// smallest amounts that come out as whole mB
		boolean ultra = grade == SteamGrade.ULTRA;
		int batchMix = ultra ? 200 : 20;
		int batchWater = ultra ? 30 : 3;
		int batchDry = batchMix - batchWater;
		int batchSteam = (int) Math.round(batchDry * grade.perWater);

		int batches = Math.min(mix.getFill(), maxMix) / batchMix;
		batches = Math.min(batches, (steam.getMaxFill() - steam.getFill()) / batchSteam);
		batches = Math.min(batches, (water.getMaxFill() - water.getFill()) / batchWater);
		if(batches <= 0) return;

		int step = ultra ? 10 : 1;
		double cold = Math.min(chill, (double) batches * batchDry * maxChillShare);
		cold = Math.min(cold, water.getMaxFill() - water.getFill() - batches * batchWater);
		this.condensed = Math.max(0, (int) (cold / step) * step);
		this.chill -= condensed;

		this.mixFlow = batches * batchMix;
		this.steamFlow = batches * batchSteam - (int) Math.round(condensed * grade.perWater);
		mix.setFill(mix.getFill() - mixFlow);
		steam.setFill(steam.getFill() + steamFlow);
		water.setFill(water.getFill() + batches * batchWater + condensed);
	}

	/** Pressure of the whole cooling loop, 0 to 1 */
	public double getPressure() {
		return steam.getMaxFill() <= 0 ? 0D : (double) steam.getFill() / steam.getMaxFill();
	}

	@Override
	public long getFluidAvailable(FluidType type, int pressure) {
		if(type == steam.getTankType() && pressure == 0) return Math.max(0, steam.getFill() - (int) (steam.getMaxFill() * workingPressure));
		return super.getFluidAvailable(type, pressure);
	}

	// opens late and closes early, so that it doesn't flutter. The steam is lost, which costs water
	protected void updateSafetyValve() {
		if(getPressure() >= 0.95D) this.safetyValve = true;
		if(getPressure() <= 0.8D) this.safetyValve = false;
		if(!safetyValve) return;

		steam.setFill(Math.max(0, steam.getFill() - (int) Math.ceil(safetyValveFlow * grade.perWater)));
		if(--ventDelay > 0) return;
		this.ventDelay = 10;
		worldObj.playSoundEffect(xCoord + 0.5, yCoord + 2.5, zCoord + 0.5, "hbm:block.steamEngineOperate", 5F, 0.5F);
		NBTTagCompound data = new NBTTagCompound();
		data.setString("type", "rbmksteam");
		PacketThreading.createAllAroundThreadedPacket(new AuxParticlePacketNT(data, xCoord + 0.5, yCoord + 3, zCoord + 0.5), new TargetPoint(worldObj.provider.dimensionId, xCoord + 0.5, yCoord + 3, zCoord + 0.5, 100));
	}

	public void setGrade(SteamGrade grade) {
		if(this.grade == grade) return;
		this.grade = grade;
		mix.setTankType(grade.mix());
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
		int level = getPercent(water);
		EnumChatFormatting color = level < 20 ? EnumChatFormatting.RED : level < 40 ? EnumChatFormatting.YELLOW : EnumChatFormatting.GREEN;
		text.add(I18nUtil.resolveKey("plant.level", color + "" + level));
		text.add(I18nUtil.resolveKey("plant.drum.flow", BobMathUtil.format(mixFlow), BobMathUtil.format(steamFlow)));
		text.add(I18nUtil.resolveKey("plant.drum.feed", BobMathUtil.format(feedFlow)));
		text.add(I18nUtil.resolveKey("plant.pressure", (getPressure() > 0.9D ? EnumChatFormatting.RED : EnumChatFormatting.GREEN) + "" + Math.round(getPressure() * 100D)));
		if(safetyValve) text.add(EnumChatFormatting.RED + I18nUtil.resolveKey("plant.drum.safetyValve"));
		if(condensed > 0) text.add(EnumChatFormatting.AQUA + I18nUtil.resolveKey("plant.drum.chilled", BobMathUtil.format(condensed)));
	}

	@Override public FluidTank[] getReceivingTanks() { return receiving; }
	@Override public FluidTank[] getSendingTanks() { return sending; }
	@Override public FluidTank[] getAllTanks() { return all; }

	@Override
	public String[] getFunctionInfo() {
		return RORFluidUtil.addFixedTankInfo(new String[] {
				PREFIX_VALUE + "level",
				PREFIX_VALUE + "pressure",
				PREFIX_VALUE + "safetyvalve",
				PREFIX_VALUE + "mixflow",
				PREFIX_VALUE + "steamflow",
				PREFIX_VALUE + "feedflow",
				PREFIX_VALUE + "condensed",
				PREFIX_VALUE + "chill",
				PREFIX_VALUE + "grade",
				PREFIX_FUNCTION + "setgrade" + NAME_SEPARATOR + "grade (0-3)"
		}, "mix", "steam", "water", "feedwater", "coldwater");
	}

	@Override
	public String provideRORValue(String name) {
		if((PREFIX_VALUE + "level").equals(name)) return "" + getPercent(water);
		if((PREFIX_VALUE + "pressure").equals(name)) return "" + Math.round(getPressure() * 100D);
		if((PREFIX_VALUE + "safetyvalve").equals(name)) return safetyValve ? "1" : "0";
		if((PREFIX_VALUE + "mixflow").equals(name)) return "" + mixFlow;
		if((PREFIX_VALUE + "steamflow").equals(name)) return "" + steamFlow;
		if((PREFIX_VALUE + "feedflow").equals(name)) return "" + feedFlow;
		if((PREFIX_VALUE + "condensed").equals(name)) return "" + condensed;
		if((PREFIX_VALUE + "chill").equals(name)) return "" + (int) chill;
		if((PREFIX_VALUE + "grade").equals(name)) return "" + grade.ordinal();
		String value = RORFluidUtil.getFixedTankValue(name, "mix", mix);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "steam", steam);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "water", water);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "feedwater", feedwater);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "coldwater", coldWater);
		return value;
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if((PREFIX_FUNCTION + "setgrade").equals(name) && params.length > 0) this.setGrade(parseGrade(params[0]));
		return null;
	}

	@Override
	public String getConfigName() {
		return "steamDrum";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		mixTankSize = IConfigurableMachine.grab(obj, "I:mixTankSize", mixTankSize);
		waterTankSize = IConfigurableMachine.grab(obj, "I:waterTankSize", waterTankSize);
		feedTankSize = IConfigurableMachine.grab(obj, "I:feedTankSize", feedTankSize);
		steamTankSize = IConfigurableMachine.grab(obj, "I:steamTankSizeInWater", steamTankSize);
		maxFeed = IConfigurableMachine.grab(obj, "I:maxFeed", maxFeed);
		maxMix = IConfigurableMachine.grab(obj, "I:maxMixture", maxMix);
		workingPressure = MathHelper.clamp_double(IConfigurableMachine.grab(obj, "D:workingPressure", workingPressure), 0D, 0.9D);
		safetyValveFlow = IConfigurableMachine.grab(obj, "I:safetyValveFlow", safetyValveFlow);
		setpoint = IConfigurableMachine.grab(obj, "D:setpoint", setpoint);
		chillPerWater = IConfigurableMachine.grab(obj, "D:chillPerColdWater", chillPerWater);
		maxChillShare = IConfigurableMachine.grab(obj, "D:maxChillShare", maxChillShare);
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("I:mixTankSize").value(mixTankSize);
		writer.name("I:waterTankSize").value(waterTankSize);
		writer.name("I:feedTankSize").value(feedTankSize);
		writer.name("I:steamTankSizeInWater").value(steamTankSize);
		writer.name("I:maxFeed").value(maxFeed);
		writer.name("I:maxMixture").value(maxMix);
		writer.name("D:workingPressure").value(workingPressure);
		writer.name("I:safetyValveFlow").value(safetyValveFlow);
		writer.name("D:setpoint").value(setpoint);
		writer.name("D:chillPerColdWater").value(chillPerWater);
		writer.name("D:maxChillShare").value(maxChillShare);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		this.grade = EnumUtil.grabEnumSafely(SteamGrade.class, nbt.getByte("grade"));
		this.chill = nbt.getDouble("chill");
		mix.readFromNBT(nbt, "mix");
		feedwater.readFromNBT(nbt, "feedwater");
		coldWater.readFromNBT(nbt, "cold");
		steam.readFromNBT(nbt, "steam");
		water.readFromNBT(nbt, "water");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		nbt.setByte("grade", (byte) grade.ordinal());
		nbt.setDouble("chill", chill);
		mix.writeToNBT(nbt, "mix");
		feedwater.writeToNBT(nbt, "feedwater");
		coldWater.writeToNBT(nbt, "cold");
		steam.writeToNBT(nbt, "steam");
		water.writeToNBT(nbt, "water");
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(FluidTank tank : all) tank.serialize(buf);
		buf.writeInt(mixFlow);
		buf.writeInt(steamFlow);
		buf.writeInt(feedFlow);
		buf.writeInt(condensed);
		buf.writeBoolean(safetyValve);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(FluidTank tank : all) tank.deserialize(buf);
		this.mixFlow = buf.readInt();
		this.steamFlow = buf.readInt();
		this.feedFlow = buf.readInt();
		this.condensed = buf.readInt();
		this.safetyValve = buf.readBoolean();
	}
}
