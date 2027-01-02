package com.hbm.tileentity.machine.plant;

import java.io.IOException;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.main.MainRegistry;
import com.hbm.main.NTMSounds;
import com.hbm.sound.AudioWrapper;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.util.BobMathUtil;
import com.hbm.util.EnumUtil;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.energymk2.IEnergyReceiverMK2;
import api.hbm.redstoneoverradio.IRORInteractive;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.MathHelper;

public class TileEntityCirculationPump extends TileEntityPlantMachine implements IEnergyReceiverMK2 {

	public static int maxFlow = 2_000;
	public static int consumption = 2;
	public static int idleConsumption = 200;
	public static long maxPower = 200_000;
	public static int spinUpTicks = 100;
	public static int coastTicks = 200;

	public FluidTank input;
	public FluidTank output;
	protected FluidTank[] receiving;
	protected FluidTank[] sending;
	protected FluidTank[] all;

	public long power;
	public double speed;
	public int flow;
	public boolean enabled = true;
	/** Percentage of the full speed the pump spins up to */
	public int speedLimit = 100;
	public PumpState state = PumpState.NOPOWER;

	private AudioWrapper audio;

	public static enum PumpState {
		RUNNING(EnumChatFormatting.GREEN), NOPOWER(EnumChatFormatting.RED), REDSTONE(EnumChatFormatting.RED), OFF(EnumChatFormatting.RED);

		public final EnumChatFormatting color;

		private PumpState(EnumChatFormatting color) {
			this.color = color;
		}
	}

	public TileEntityCirculationPump() {
		this.input = new FluidTank(Fluids.WATER, maxFlow * 4);
		this.output = new FluidTank(Fluids.WATER, maxFlow * 4).withPressure(1);
		this.receiving = new FluidTank[] {input};
		this.sending = new FluidTank[] {output};
		this.all = new FluidTank[] {input, output};
	}

	@Override
	public void updateEntity() {

		if(!worldObj.isRemote) {
			this.updatePorts();
			this.pump();
			this.saveIfChanged(power, speed);
			this.networkPackNT(50);
		} else {
			this.updateSound();
		}
	}

	protected void pump() {
		double target = speedLimit / 100D;
		double slower = Math.max(0D, speed - 1D / coastTicks);
		double nextSpeed = speed > target ? Math.max(target, slower) : Math.min(target, speed + 1D / spinUpTicks);

		if(!enabled) this.state = PumpState.OFF;
		else if(isRedstonePowered()) this.state = PumpState.REDSTONE;
		else if(power < idleConsumption + (long) (maxFlow * nextSpeed) * consumption) this.state = PumpState.NOPOWER;
		else this.state = PumpState.RUNNING;

		boolean running = state == PumpState.RUNNING;
		this.speed = running ? nextSpeed : slower;

		this.flow = Math.min((int) (maxFlow * speed), Math.min(input.getFill(), output.getMaxFill() - output.getFill()));
		input.setFill(input.getFill() - flow);
		output.setFill(output.getFill() + flow);
		if(running) this.power -= idleConsumption + (long) flow * consumption;
	}

	protected void updateSound() {
		if(speed > 0 && MainRegistry.proxy.me().getDistance(xCoord + 0.5, yCoord + 1.5, zCoord + 0.5) < 30) {
			if(audio == null) {
				audio = createAudioLoop();
				audio.startSound();
			} else if(!audio.isPlaying()) {
				audio = rebootAudio(audio);
			}
			audio.keepAlive();
			audio.updateVolume(this.getVolume((float) speed));
			audio.updatePitch(0.4F + (float) speed * 0.4F);
		} else {
			this.stopAudio();
		}
	}

	protected void stopAudio() {
		if(audio == null) return;
		audio.stopSound();
		audio = null;
	}

	@Override
	public AudioWrapper createAudioLoop() {
		return MainRegistry.proxy.getLoopedSound(NTMSounds.ELECTRIC_MOTOR_LOOP, xCoord + 0.5F, yCoord + 1.5F, zCoord + 0.5F, getVolume((float) speed), 20F, 0.4F + (float) speed * 0.4F, 20).setSpread(1.2F);
	}

	@Override
	public void onChunkUnload() {
		super.onChunkUnload();
		this.stopAudio();
	}

	@Override
	public void invalidate() {
		super.invalidate();
		this.stopAudio();
	}

	@Override
	protected boolean queryRedstonePower() {
		return isAnyBlockPowered(3);
	}

	@Override
	protected void addPowerOverlay(List<String> text) {
		text.add(EnumChatFormatting.GREEN + "-> " + EnumChatFormatting.RESET + BobMathUtil.getShortNumber(power) + "HE / " + BobMathUtil.getShortNumber(maxPower) + "HE");
	}

	@Override
	protected void addStateOverlay(List<String> text) {
		text.add(I18nUtil.resolveKey("plant.flow", BobMathUtil.format(flow)));
		text.add(I18nUtil.resolveKey("plant.pump.speed", "" + getSpeedPercent()));
		if(speedLimit < 100) text.add(I18nUtil.resolveKey("plant.pump.limit", "" + speedLimit));
		text.add(state.color + I18nUtil.resolveKey(state == PumpState.OFF ? "plant.off" : "plant.pump." + state.name().toLowerCase(java.util.Locale.US)));
		if(state != PumpState.RUNNING && speed > 0) text.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("plant.pump.coasting"));
	}

	public int getSpeedPercent() {
		return (int) Math.round(speed * 100);
	}

	@Override public FluidTank[] getReceivingTanks() { return receiving; }
	@Override public FluidTank[] getSendingTanks() { return sending; }
	@Override public FluidTank[] getAllTanks() { return all; }

	@Override public long getPower() { return power; }
	@Override public void setPower(long power) { this.power = power; }
	@Override public long getMaxPower() { return maxPower; }

	@Override
	public String[] getFunctionInfo() {
		return RORFluidUtil.addFixedTankInfo(new String[] {
				PREFIX_VALUE + "speed",
				PREFIX_VALUE + "speedlimit",
				PREFIX_VALUE + "flow",
				PREFIX_VALUE + "power",
				PREFIX_VALUE + "powerpercent",
				PREFIX_VALUE + "running",
				PREFIX_VALUE + "coasting",
				PREFIX_VALUE + "nopower",
				PREFIX_VALUE + "redstone",
				PREFIX_VALUE + "enabled",
				PREFIX_FUNCTION + "setspeed" + NAME_SEPARATOR + "percent",
				PREFIX_FUNCTION + "setenabled" + NAME_SEPARATOR + "bool"
		}, "input", "output");
	}

	@Override
	public String provideRORValue(String name) {
		if((PREFIX_VALUE + "speed").equals(name)) return "" + getSpeedPercent();
		if((PREFIX_VALUE + "speedlimit").equals(name)) return "" + speedLimit;
		if((PREFIX_VALUE + "flow").equals(name)) return "" + flow;
		if((PREFIX_VALUE + "power").equals(name)) return "" + power;
		if((PREFIX_VALUE + "powerpercent").equals(name)) return "" + (maxPower <= 0 ? 0 : power * 100 / maxPower);
		if((PREFIX_VALUE + "running").equals(name)) return state == PumpState.RUNNING ? "1" : "0";
		if((PREFIX_VALUE + "coasting").equals(name)) return state != PumpState.RUNNING && speed > 0 ? "1" : "0";
		if((PREFIX_VALUE + "nopower").equals(name)) return state == PumpState.NOPOWER ? "1" : "0";
		if((PREFIX_VALUE + "redstone").equals(name)) return state == PumpState.REDSTONE ? "1" : "0";
		if((PREFIX_VALUE + "enabled").equals(name)) return enabled ? "1" : "0";
		String value = RORFluidUtil.getFixedTankValue(name, "input", input);
		if(value == null) value = RORFluidUtil.getFixedTankValue(name, "output", output);
		return value;
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if((PREFIX_FUNCTION + "setenabled").equals(name) && params.length > 0) {
			this.enabled = IRORInteractive.parseBool(params[0]);
			this.markChanged();
		}
		if((PREFIX_FUNCTION + "setspeed").equals(name) && params.length > 0) {
			this.speedLimit = IRORInteractive.parseInt(params[0], 0, 100);
			this.markChanged();
		}
		return null;
	}

	@Override
	public String getConfigName() {
		return "circulationPump";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		maxFlow = IConfigurableMachine.grab(obj, "I:maxFlow", maxFlow);
		consumption = IConfigurableMachine.grab(obj, "I:consumptionPerMB", consumption);
		idleConsumption = IConfigurableMachine.grab(obj, "I:idleConsumption", idleConsumption);
		maxPower = IConfigurableMachine.grab(obj, "L:maxPower", maxPower);
		spinUpTicks = Math.max(1, IConfigurableMachine.grab(obj, "I:spinUpTicks", spinUpTicks));
		coastTicks = Math.max(1, IConfigurableMachine.grab(obj, "I:coastTicks", coastTicks));
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("I:maxFlow").value(maxFlow);
		writer.name("I:consumptionPerMB").value(consumption);
		writer.name("I:idleConsumption").value(idleConsumption);
		writer.name("L:maxPower").value(maxPower);
		writer.name("I:spinUpTicks").value(spinUpTicks);
		writer.name("I:coastTicks").value(coastTicks);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		input.readFromNBT(nbt, "in");
		output.readFromNBT(nbt, "out");
		this.power = nbt.getLong("power");
		this.speed = MathHelper.clamp_double(nbt.getDouble("speed"), 0D, 1D);
		this.enabled = !nbt.getBoolean("disabled");
		this.speedLimit = nbt.hasKey("limit") ? MathHelper.clamp_int(nbt.getInteger("limit"), 0, 100) : 100;
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		input.writeToNBT(nbt, "in");
		output.writeToNBT(nbt, "out");
		nbt.setLong("power", power);
		nbt.setDouble("speed", speed);
		nbt.setBoolean("disabled", !enabled);
		nbt.setInteger("limit", speedLimit);
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(FluidTank tank : all) tank.serialize(buf);
		buf.writeLong(power);
		buf.writeFloat((float) speed);
		buf.writeInt(flow);
		buf.writeByte(speedLimit);
		buf.writeByte((byte) state.ordinal());
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(FluidTank tank : all) tank.deserialize(buf);
		this.power = buf.readLong();
		this.speed = buf.readFloat();
		this.flow = buf.readInt();
		this.speedLimit = buf.readByte();
		this.state = EnumUtil.grabEnumSafely(PumpState.class, buf.readByte());
	}
}
