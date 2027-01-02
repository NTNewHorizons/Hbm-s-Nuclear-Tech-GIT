package com.hbm.tileentity.machine.plant;

import java.io.IOException;
import java.util.List;

import com.google.gson.JsonObject;
import com.google.gson.stream.JsonWriter;
import com.hbm.inventory.fluid.FluidType;
import com.hbm.inventory.fluid.Fluids;
import com.hbm.inventory.fluid.tank.FluidTank;
import com.hbm.tileentity.IConfigurableMachine;
import com.hbm.tileentity.machine.rbmk.TileEntityRBMKBoiler;
import com.hbm.util.BobMathUtil;
import com.hbm.util.RORFluidUtil;
import com.hbm.util.i18n.I18nUtil;

import api.hbm.redstoneoverradio.IRORInteractive;
import io.netty.buffer.ByteBuf;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.util.EnumChatFormatting;

public class TileEntityEmergencyTank extends TileEntityPlantMachine {

	public static int tankSize = 500_000;
	public static int maxFlow = 2_000;
	public static int nitrogenTankSize = 10_000;
	/** mB of water that 1mB of nitrogen pushes out */
	public static int waterPerNitrogen = 50;
	/** Share of the full flow that is left without any nitrogen */
	public static double gravityFlow = 0.1D;

	public FluidTank store;
	public FluidTank nitrogen;
	/** One tick worth of pressurized water, goes back into the store when closed */
	public FluidTank output;
	protected FluidTank[] receiving;
	protected FluidTank[] sending;
	protected FluidTank[] all;

	public boolean open;
	public boolean rorOpen;
	/** Opens by itself as soon as the steam channels run dry */
	public boolean armed = true;
	public boolean triggered;
	private int checkTimer;
	private int nitrogenUse;
	public int flow;

	public TileEntityEmergencyTank() {
		this.store = new FluidTank(Fluids.WATER, tankSize);
		this.output = new FluidTank(Fluids.WATER, maxFlow).withPressure(1);
		this.nitrogen = new FluidTank(Fluids.NITROGEN, nitrogenTankSize);
		this.receiving = new FluidTank[] {store, nitrogen};
		this.sending = new FluidTank[] {output};
		this.all = new FluidTank[] {store, nitrogen, output};
	}

	@Override
	public void updateEntity() {
		if(worldObj.isRemote) return;

		this.updatePorts();
		if(--checkTimer <= 0) {
			this.checkTimer = 20;
			this.checkChannels();
		}
		this.open = rorOpen || triggered || isRedstonePowered();

		int limit = (int) Math.ceil(maxFlow * Math.max(getPressure(), gravityFlow));
		int moved = open ? Math.min(limit, Math.min(store.getFill(), output.getMaxFill() - output.getFill())) : -Math.min(output.getFill(), store.getMaxFill() - store.getFill());
		store.setFill(store.getFill() - moved);
		output.setFill(output.getFill() + moved);
		this.flow = Math.max(0, moved);

		this.nitrogenUse += flow;
		int used = Math.min(nitrogenUse / waterPerNitrogen, nitrogen.getFill());
		this.nitrogenUse %= waterPerNitrogen;
		nitrogen.setFill(nitrogen.getFill() - used);

		this.saveIfChanged();
		this.networkPackNT(50);
	}

	/** Pressure of the nitrogen cushion, 0 to 1 */
	public double getPressure() {
		return nitrogen.getMaxFill() <= 0 ? 0D : Math.sqrt((double) nitrogen.getFill() / nitrogen.getMaxFill());
	}

	// like a check valve, the nitrogen pushes the water in once the pumps can't hold against it anymore
	protected void checkChannels() {
		if(!armed || fluidOutPorts == null || fluidOutPorts.length == 0 || fluidOutPorts[0].getNetwork() == null) {
			this.triggered = false;
			return;
		}
		long fill = 0, capacity = 0;
		for(Object receiver : fluidOutPorts[0].getNetwork().receiverEntries) {
			if(!(receiver instanceof TileEntityRBMKBoiler) || ((TileEntityRBMKBoiler) receiver).isInvalid()) continue;
			TileEntityRBMKBoiler channel = (TileEntityRBMKBoiler) receiver;
			if(channel.heat < 80D) continue; // cold reactors are just being filled up
			fill += channel.feed.getFill();
			capacity += channel.feed.getMaxFill();
		}
		double level = capacity > 0 ? (double) fill / capacity : 1D;
		boolean was = this.triggered;
		if(level < 0.3D) this.triggered = true;
		if(level > 0.8D) this.triggered = false;
		if(triggered && !was) worldObj.playSoundEffect(xCoord + 0.5, yCoord + 2, zCoord + 0.5, "hbm:block.steamEngineOperate", 4F, 0.75F);
	}

	@Override
	public long getProviderSpeed(FluidType type, int pressure) {
		return open ? maxFlow : 0;
	}

	@Override
	protected boolean queryRedstonePower() {
		return isAnyBlockPowered(4);
	}

	@Override
	protected void addStateOverlay(List<String> text) {
		text.add(I18nUtil.resolveKey("plant.level", "" + getPercent(store)));
		text.add(I18nUtil.resolveKey("plant.pressure", (getPressure() < 0.5D ? EnumChatFormatting.RED : EnumChatFormatting.GREEN) + "" + Math.round(getPressure() * 100D)));
		text.add(I18nUtil.resolveKey(armed ? "plant.tank.armed" : "plant.tank.disarmed"));
		if(open) {
			text.add(I18nUtil.resolveKey("plant.flow", BobMathUtil.format(flow)));
			text.add(EnumChatFormatting.GREEN + I18nUtil.resolveKey("plant.tank.open"));
		} else {
			text.add(EnumChatFormatting.YELLOW + I18nUtil.resolveKey("plant.tank.closed"));
		}
	}

	@Override public FluidTank[] getReceivingTanks() { return receiving; }
	@Override public FluidTank[] getSendingTanks() { return sending; }
	@Override public FluidTank[] getAllTanks() { return all; }

	@Override
	public String[] getFunctionInfo() {
		return RORFluidUtil.addFixedTankInfo(new String[] {
				PREFIX_VALUE + "level",
				PREFIX_VALUE + "pressure",
				PREFIX_VALUE + "armed",
				PREFIX_VALUE + "triggered",
				PREFIX_VALUE + "flow",
				PREFIX_VALUE + "open",
				PREFIX_VALUE + "redstone",
				PREFIX_VALUE + "radio",
				PREFIX_FUNCTION + "setopen" + NAME_SEPARATOR + "bool",
				PREFIX_FUNCTION + "setarmed" + NAME_SEPARATOR + "bool"
		}, "water", "nitrogen");
	}

	@Override
	public String provideRORValue(String name) {
		if((PREFIX_VALUE + "level").equals(name)) return "" + getPercent(store);
		if((PREFIX_VALUE + "flow").equals(name)) return "" + flow;
		if((PREFIX_VALUE + "open").equals(name)) return open ? "1" : "0";
		if((PREFIX_VALUE + "redstone").equals(name)) return isRedstonePowered() ? "1" : "0";
		if((PREFIX_VALUE + "radio").equals(name)) return rorOpen ? "1" : "0";
		if((PREFIX_VALUE + "pressure").equals(name)) return "" + Math.round(getPressure() * 100D);
		if((PREFIX_VALUE + "armed").equals(name)) return armed ? "1" : "0";
		if((PREFIX_VALUE + "triggered").equals(name)) return triggered ? "1" : "0";
		String value = RORFluidUtil.getFixedTankValue(name, "water", store);
		return value != null ? value : RORFluidUtil.getFixedTankValue(name, "nitrogen", nitrogen);
	}

	@Override
	public String runRORFunction(String name, String[] params) {
		if((PREFIX_FUNCTION + "setopen").equals(name) && params.length > 0) {
			this.rorOpen = IRORInteractive.parseBool(params[0]);
			this.markChanged();
		}
		if((PREFIX_FUNCTION + "setarmed").equals(name) && params.length > 0) {
			this.armed = IRORInteractive.parseBool(params[0]);
			this.markChanged();
		}
		return null;
	}

	@Override
	public String getConfigName() {
		return "emergencyTank";
	}

	@Override
	public void readIfPresent(JsonObject obj) {
		tankSize = IConfigurableMachine.grab(obj, "I:tankSize", tankSize);
		maxFlow = IConfigurableMachine.grab(obj, "I:maxFlow", maxFlow);
		nitrogenTankSize = IConfigurableMachine.grab(obj, "I:nitrogenTankSize", nitrogenTankSize);
		waterPerNitrogen = Math.max(1, IConfigurableMachine.grab(obj, "I:waterPerNitrogen", waterPerNitrogen));
	}

	@Override
	public void writeConfig(JsonWriter writer) throws IOException {
		writer.name("I:tankSize").value(tankSize);
		writer.name("I:maxFlow").value(maxFlow);
		writer.name("I:nitrogenTankSize").value(nitrogenTankSize);
		writer.name("I:waterPerNitrogen").value(waterPerNitrogen);
	}

	@Override
	public void readFromNBT(NBTTagCompound nbt) {
		super.readFromNBT(nbt);
		store.readFromNBT(nbt, "store");
		if(nbt.hasKey("n2")) nitrogen.readFromNBT(nbt, "n2");
		this.armed = !nbt.getBoolean("disarmed");
		this.triggered = nbt.getBoolean("triggered");
		output.readFromNBT(nbt, "out");
		this.rorOpen = nbt.getBoolean("rorOpen");
	}

	@Override
	public void writeToNBT(NBTTagCompound nbt) {
		super.writeToNBT(nbt);
		store.writeToNBT(nbt, "store");
		nitrogen.writeToNBT(nbt, "n2");
		nbt.setBoolean("disarmed", !armed);
		nbt.setBoolean("triggered", triggered);
		output.writeToNBT(nbt, "out");
		nbt.setBoolean("rorOpen", rorOpen);
	}

	@Override
	public void serialize(ByteBuf buf) {
		super.serialize(buf);
		for(FluidTank tank : all) tank.serialize(buf);
		buf.writeBoolean(open);
		buf.writeBoolean(armed);
		buf.writeBoolean(triggered);
		buf.writeInt(flow);
	}

	@Override
	public void deserialize(ByteBuf buf) {
		super.deserialize(buf);
		for(FluidTank tank : all) tank.deserialize(buf);
		this.open = buf.readBoolean();
		this.armed = buf.readBoolean();
		this.triggered = buf.readBoolean();
		this.flow = buf.readInt();
	}
}
